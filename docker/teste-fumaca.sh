#!/usr/bin/env bash
# Teste de fumaça do docker compose local (fatia 9). Confere a API de produção no compose.
#
# Uso (na raiz do projeto, com a pilha de pé: docker compose up --build -d):
#   bash docker/teste-fumaca.sh            # tudo, inclusive reiniciar a pilha (D7, D8, D10)
#   bash docker/teste-fumaca.sh --rapido   # só os checks que não reiniciam a pilha
#   bash docker/teste-fumaca.sh --dev      # inclui o api-dev (perfil dev); suba antes com: docker compose --profile dev up --build -d
#
# Termina com código 0 só se nada falhou. Check que não pôde rodar aparece como [PULOU] e não conta como ok.
set -u
cd "$(dirname "$0")/.."

BASE="${BASE_API:-http://localhost:8080}"
BASE_DEV="${BASE_API_DEV:-http://localhost:8081}"
RAPIDO=0; DEV=0
for arg in "$@"; do
  case "$arg" in --rapido) RAPIDO=1 ;; --dev) DEV=1 ;; esac
done
# Com --dev o compose inclui o perfil dev em todos os comandos do script (ps, down, up, logs).
[ "$DEV" -eq 1 ] && export COMPOSE_PROFILES=dev

OK=0; FALHAS=0; PULOS=0
ok()    { echo "  [ok]     $*"; OK=$((OK + 1)); }
falha() { echo "  [FALHA]  $*"; FALHAS=$((FALHAS + 1)); }
pulou() { echo "  [PULOU]  $*"; PULOS=$((PULOS + 1)); }
secao() { echo; echo "== $*"; }
confere() { # descricao esperado obtido
  if [ "$2" = "$3" ]; then ok "$1 ($3)"; else falha "$1: esperado '$2', obtido '$3'"; fi
}
http() { curl -s -o /dev/null -w '%{http_code}' "$@"; }

if [ ! -f docker/ambiente.env ]; then
  echo "Falta o arquivo docker/ambiente.env. Rode: cp docker/ambiente.env.example docker/ambiente.env"
  exit 2
fi
set -a; source <(tr -d '\r' < docker/ambiente.env); set +a

# Se o script for interrompido no meio do D8, devolve as chaves ao lugar.
restaurar_chaves() {
  if [ -d docker/chaves.bak ]; then
    rmdir docker/chaves 2>/dev/null
    [ -d docker/chaves ] || mv docker/chaves.bak docker/chaves
  fi
}
trap restaurar_chaves EXIT

esperar_saudavel() { # servico; até 3 minutos
  local id st
  for _ in $(seq 1 90); do
    id=$(docker compose ps -q "$1" 2>/dev/null)
    if [ -n "$id" ]; then
      st=$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$id" 2>/dev/null)
      [ "$st" = "healthy" ] && return 0
    fi
    sleep 2
  done
  return 1
}

gerar_cpf() { # CPF válido aleatório, só dígitos
  local n i s d1 d2
  while :; do
    n=(); for i in 0 1 2 3 4 5 6 7 8; do n[$i]=$((RANDOM % 10)); done
    [ "${n[0]}" != "${n[1]}" ] && break
  done
  s=0; for i in 0 1 2 3 4 5 6 7 8; do s=$((s + n[i] * (10 - i))); done
  d1=$(((s * 10) % 11)); [ "$d1" -ge 10 ] && d1=0
  s=0; for i in 0 1 2 3 4 5 6 7 8; do s=$((s + n[i] * (11 - i))); done
  s=$((s + d1 * 2))
  d2=$(((s * 10) % 11)); [ "$d2" -ge 10 ] && d2=0
  echo "${n[0]}${n[1]}${n[2]}${n[3]}${n[4]}${n[5]}${n[6]}${n[7]}${n[8]}${d1}${d2}"
}

cadastrar_cliente() { # email cpf -> código HTTP
  http -X POST "${3:-$BASE}/api/v1/clientes" -H 'Content-Type: application/json' -d \
    "{\"nome\":\"Maria Teste\",\"email\":\"$1\",\"senha\":\"senhaSegura123\",\"cpf\":\"$2\",\"telefone\":\"(11) 90000-0000\",\"endereco\":{\"logradouro\":\"Rua A\",\"numero\":\"1\",\"bairro\":\"Centro\",\"cidade\":\"Sao Paulo\",\"uf\":\"SP\",\"cep\":\"01001-000\"}}"
}

MAILPIT="${MAILPIT_URL:-http://localhost:8025}"

login_cliente() { # email -> "corpo|codigo_http"
  curl -s -w '|%{http_code}' -X POST "${2:-$BASE}/api/v1/auth/login" -H 'Content-Type: application/json' \
    -d "{\"email\":\"$1\",\"senha\":\"senhaSegura123\"}"
}

esperar_emails() { # quantidade esperada; imprime o total que o Mailpit tem (espera até 15 s)
  local total=0
  for _ in $(seq 1 15); do
    total=$(curl -s "$MAILPIT/api/v1/messages" | sed -n 's/.*"total":\([0-9]*\).*/\1/p')
    [ "${total:-0}" -ge "$1" ] && break
    sleep 1
  done
  echo "${total:-0}"
}

codigo_do_ultimo_email() { # primeiro número de 6 dígitos do texto do e-mail mais recente
  local id
  id=$(curl -s "$MAILPIT/api/v1/messages" | sed -n 's/.*"messages":\[{"ID":"\([^"]*\)".*/\1/p')
  [ -n "$id" ] && curl -s "$MAILPIT/api/v1/message/$id" | sed -n 's/.*"Text":"\([^"]*\)".*/\1/p' | grep -oE '[0-9]{6}' | head -1
}

desafios_no_banco() { # quantidade de linhas em desafio_mfa
  docker compose exec -T postgres psql -U "$POSTGRES_USER" -d delivery -tAc 'select count(*) from desafio_mfa' 2> /dev/null | tr -d ' \r'
}

token_admin() {
  curl -s -X POST "$BASE/api/v1/auth/login" -H 'Content-Type: application/json' \
    -d "{\"email\":\"${ADMIN_EMAIL}\",\"senha\":\"${ADMIN_SENHA_INICIAL}\"}" | sed -n 's/.*"token":"\([^"]*\)".*/\1/p'
}

# Verifica a assinatura RS256 de um JWT com uma chave pública PEM. Imprime "ok" ou "invalida".
assinatura() { # token chave_publica.pem
  local h p s sig tmp r
  IFS=. read -r h p s <<< "$1"
  sig=$(printf '%s' "$s" | tr '_-' '/+')
  while [ $((${#sig} % 4)) -ne 0 ]; do sig="$sig="; done
  tmp=$(mktemp -d)
  printf '%s' "$sig" | base64 -d > "$tmp/sig.bin"
  printf '%s' "$h.$p" > "$tmp/dados.txt"
  r=$(openssl dgst -sha256 -verify "$2" -signature "$tmp/sig.bin" "$tmp/dados.txt" 2>&1)
  rm -rf "$tmp"
  case "$r" in *"Verified OK"*) echo ok ;; *) echo invalida ;; esac
}

# ---------------------------------------------------------------------------------------------
secao "D1: a pilha sobe e a API responde"
SERVICOS="postgres mailpit api"; [ "$DEV" -eq 1 ] && SERVICOS="$SERVICOS api-dev"
for svc in $SERVICOS; do
  id=$(docker compose ps -q "$svc" 2>/dev/null)
  if [ -z "$id" ]; then
    falha "serviço $svc não está de pé (rode: docker compose up --build -d)"
  else
    confere "serviço $svc saudável" "healthy" "$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$id")"
  fi
done
confere "GET /q/openapi" 200 "$(http "$BASE/q/openapi")"

secao "D2: sem Swagger UI e sem a simulação do PIX em produção"
confere "GET /q/swagger-ui" 404 "$(http "$BASE/q/swagger-ui")"
confere "GET /q/swagger-ui/" 404 "$(http "$BASE/q/swagger-ui/")"
confere "POST simular-confirmacao" 404 \
  "$(http -X POST "$BASE/api/v1/pagamentos/3f2b8c1e-5a4d-4e8b-9c3a-1d2e3f4a5b6c/simular-confirmacao")"

secao "D3: o contrato de produção não cita simular-confirmacao"
confere "ocorrências em /q/openapi" 0 "$(curl -s "$BASE/q/openapi?format=json" | grep -c 'simular-confirmacao')"

secao "D5: login do ADMIN (sem MFA)"
TOKEN=$(token_admin)
if [ -n "$TOKEN" ]; then ok "login do ADMIN devolveu token"; else falha "login do ADMIN sem token"; fi

# Fluxo da MFA de ponta a ponta numa API: cadastro, login, e-mail no Mailpit, verificação e código fora dos logs.
fluxo_mfa() { # base_url servico_do_compose
  local base="$1" svc="$2" email cpf login desafio codigo verif
  email="mfa$RANDOM$RANDOM@exemplo.com"; cpf=$(gerar_cpf)
  curl -s -X DELETE "$MAILPIT/api/v1/messages" > /dev/null
  confere "[$svc] cadastro do cliente" 201 "$(cadastrar_cliente "$email" "$cpf" "$base")"
  login=$(login_cliente "$email" "$base")
  confere "[$svc] login do cliente (primeiro passo)" 200 "${login##*|}"
  desafio=$(printf '%s' "${login%|*}" | sed -n 's/.*"desafio":"\([^"]*\)".*/\1/p')
  if [ -n "$desafio" ] && printf '%s' "${login%|*}" | grep -q '"expiraEm"'; then ok "[$svc] resposta traz desafio e expiraEm"; else falha "[$svc] resposta sem desafio/expiraEm: ${login%|*}"; fi
  confere "[$svc] e-mails na caixa do Mailpit" 1 "$(esperar_emails 1)"
  codigo=$(codigo_do_ultimo_email)
  if printf '%s' "$codigo" | grep -qE '^[0-9]{6}$'; then ok "[$svc] o e-mail traz um código de 6 dígitos"; else falha "[$svc] código não encontrado no e-mail (obtido: '$codigo')"; fi
  verif=$(curl -s -w '|%{http_code}' -X POST "$base/api/v1/auth/mfa/verificar" -H 'Content-Type: application/json' \
    -d "{\"desafio\":\"$desafio\",\"codigo\":\"$codigo\"}")
  confere "[$svc] POST /auth/mfa/verificar com o código do e-mail" 200 "${verif##*|}"
  if printf '%s' "${verif%|*}" | grep -q '"token"'; then ok "[$svc] a verificação devolveu o token"; else falha "[$svc] verificação sem token"; fi
  if [ -n "$codigo" ]; then
    confere "[$svc] ocorrências do código nos logs (nunca logar código de acesso)" 0 "$(docker compose logs "$svc" 2>&1 | grep -c -w "$codigo")"
  fi
}

secao "D4: cliente faz login com MFA e o código chega à caixa do Mailpit"
fluxo_mfa "$BASE" api

if [ "$DEV" -eq 1 ]; then
  secao "D6: api-dev (perfil dev) com Swagger UI, simulação do PIX e e-mail no Mailpit"
  confere "GET /q/swagger-ui/ na api-dev" 200 "$(http "$BASE_DEV/q/swagger-ui/")"
  confere "simular-confirmacao no contrato da api-dev" 1 "$(curl -s "$BASE_DEV/q/openapi?format=json" | grep -c 'simular-confirmacao')"
  confere "POST simular-confirmacao sem token (a rota existe)" 401 \
    "$(http -X POST "$BASE_DEV/api/v1/pagamentos/3f2b8c1e-5a4d-4e8b-9c3a-1d2e3f4a5b6c/simular-confirmacao")"
  fluxo_mfa "$BASE_DEV" api-dev
else
  secao "Sem o perfil dev o api-dev não existe"
  confere "contêineres do api-dev" 0 "$(docker ps -aq --filter label=com.docker.compose.project=delivery --filter label=com.docker.compose.service=api-dev | wc -l | tr -d ' ')"
fi
secao "D9: a chave de dev não está na imagem; só a chave do compose assina"
IMG=$(docker inspect -f '{{.Image}}' "$(docker compose ps -q api 2>/dev/null)" 2>/dev/null)
if [ -z "$IMG" ]; then
  falha "imagem da api não encontrada"
else
  confere "arquivos *.pem em /app" 0 "$(docker run --rm --entrypoint sh "$IMG" -c 'find /app -name "*.pem" | wc -l' | tr -d ' \r')"
  confere "chave privada em texto em /app" 0 "$(docker run --rm --entrypoint sh "$IMG" -c 'grep -rlaE "BEGIN (RSA )?PRIVATE KEY" /app 2>/dev/null | wc -l' | tr -d ' \r')"
  confere "*.pem dentro do jar da aplicação" 0 "$(docker run --rm --entrypoint sh "$IMG" -c 'cat /app/app/*.jar | grep -c -a -E "(private|public)Key\.pem"' | tr -d ' \r')"
fi
if ! command -v openssl > /dev/null; then
  pulou "assinatura do token (openssl não encontrado)"
elif [ -z "$TOKEN" ]; then
  falha "assinatura do token: sem token"
else
  confere "token assinado com a chave do compose" ok "$(assinatura "$TOKEN" docker/chaves/publicKey.pem)"
  if [ -f src/main/resources/publicKey.pem ]; then
    confere "token NÃO valida com a chave de dev" invalida "$(assinatura "$TOKEN" src/main/resources/publicKey.pem)"
  else
    pulou "chave de dev (src/main/resources/publicKey.pem) não existe neste clone"
  fi
fi

# ---------------------------------------------------------------------------------------------
if [ "$RAPIDO" -eq 1 ]; then
  secao "D7, D8 e D10 ignorados (--rapido)"
  pulou "D7 persistência, D8 chaves ausentes, D10 sem MFA_SEGREDO"
else
  secao "D7: os dados sobrevivem a down; down -v zera"
  EMAIL="fumaca$RANDOM$RANDOM@exemplo.com"; CPF=$(gerar_cpf)
  confere "cadastro novo" 201 "$(cadastrar_cliente "$EMAIL" "$CPF")"
  docker compose down > /dev/null 2>&1
  docker compose up -d --wait > /dev/null 2>&1 || falha "a pilha não voltou depois do down"
  confere "mesmo cadastro depois de down/up (dado persistiu)" 409 "$(cadastrar_cliente "$EMAIL" "$CPF")"
  docker compose down -v > /dev/null 2>&1
  docker compose up -d --wait > /dev/null 2>&1 || falha "a pilha não voltou depois do down -v"
  confere "mesmo cadastro depois de down -v (banco zerado)" 201 "$(cadastrar_cliente "$EMAIL" "$CPF")"

  secao "MFA: com o Mailpit parado o login do cliente devolve 503 e nenhum desafio é criado"
  EMAIL_503="mfa503$RANDOM$RANDOM@exemplo.com"; CPF_503=$(gerar_cpf)
  confere "cadastro do cliente" 201 "$(cadastrar_cliente "$EMAIL_503" "$CPF_503")"
  ANTES=$(desafios_no_banco)
  docker compose stop mailpit > /dev/null 2>&1
  confere "login com o Mailpit parado" 503 "$(login_cliente "$EMAIL_503" | sed 's/.*|//')"
  DEPOIS=$(desafios_no_banco)
  if printf '%s%s' "$ANTES" "$DEPOIS" | grep -qE '^[0-9]+$' && [ -n "$ANTES" ] && [ -n "$DEPOIS" ]; then
    confere "desafios criados pelo login que falhou" 0 "$((DEPOIS - ANTES))"
  else
    falha "não consegui contar os desafios no banco (antes='$ANTES', depois='$DEPOIS')"
  fi
  docker compose start mailpit > /dev/null 2>&1
  esperar_saudavel mailpit && ok "mailpit de volta" || falha "mailpit não voltou"

  secao "D8: sem as chaves o compose falha com instrução e não gera chave"
  docker compose down > /dev/null 2>&1
  mv docker/chaves docker/chaves.bak
  docker compose up -d > /dev/null 2>&1
  RC=$?
  LOGS=$(docker compose logs verificar-chaves 2>&1)
  [ "$RC" -ne 0 ] && ok "docker compose up falhou (código $RC)" || falha "docker compose up deveria falhar sem as chaves"
  case "$LOGS" in *gerar-chaves*) ok "a mensagem cita docker/gerar-chaves" ;; *) falha "mensagem sem docker/gerar-chaves: $LOGS" ;; esac
  if [ -s docker/chaves/privateKey.pem ] || [ -s docker/chaves/publicKey.pem ]; then falha "o compose gerou chave sozinho"; else ok "nenhuma chave foi gerada em silêncio"; fi
  docker compose down > /dev/null 2>&1
  restaurar_chaves
  [ -s docker/chaves/privateKey.pem ] && ok "chaves restauradas" || falha "não consegui restaurar docker/chaves"

  secao "D10: sem MFA_SEGREDO a api não sobe e o log cita o segredo"
  SAIDA=$(docker compose run --rm --no-deps -e MFA_SEGREDO= api 2>&1); RC=$?
  [ "$RC" -ne 0 ] && ok "api falhou sem MFA_SEGREDO (código $RC)" || falha "api subiu sem MFA_SEGREDO"
  case "$SAIDA" in *delivery.mfa.segredo*) ok "o log cita a propriedade delivery.mfa.segredo (MFA_SEGREDO)" ;; *) falha "o log não cita delivery.mfa.segredo" ;; esac

  secao "Deixando a pilha de pé"
  docker compose up -d --wait > /dev/null 2>&1 && ok "pilha de volta" || falha "a pilha não voltou ao final"
fi

echo
echo "Resumo: $OK ok, $FALHAS falha(s), $PULOS pulado(s)"
[ "$FALHAS" -eq 0 ] || exit 1
