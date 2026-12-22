# Roteiro de verificação do T4 (#42): documentação, PowerShell e conferência no PC

Fatia 9, spec `docs/specs/09-docker-compose-local.md`. Este é o último ticket da fatia e o único que precisa de uma pessoa: o que os T1 a T3 provaram foi com Git Bash e Docker Desktop; aqui se prova que **funciona para quem usa PowerShell numa máquina limpa** e que a documentação basta para alguém chegar lá sozinho.

Tempo estimado: 45 a 60 minutos, com o primeiro build do Docker (alguns minutos) incluído.
Os passos 1 e 2 produzem arquivos; os passos 3 a 8 são conferência. Ao final, anexe no #42: a saída dos scripts, os tempos de build, as capturas (sem dado pessoal) e o `git status`.

---

## 0. Preparação

Pré-requisitos (conferir antes de começar):

| Item | Como conferir | Esperado |
|---|---|---|
| T1, T2 e T3 na `main` | `gh pr view 44 --json state`, `46`, `47` | os três `MERGED` (o #47, do T3, ainda estava aberto quando este roteiro foi escrito) |
| Docker Desktop em execução | `docker info` | sem erro de conexão |
| Memória para o Docker | Docker Desktop > Settings > Resources | pelo menos 4 GB |
| Portas livres | `Get-NetTCPConnection -LocalPort 8080,8081,8025 -State Listen` | nenhuma linha |
| `openssl` no PATH | `Get-Command openssl` | um caminho (o Git for Windows traz um em `C:\Program Files\Git\usr\bin\openssl.exe`) |
| Pilha antiga parada | `docker compose --profile dev down -v` | sem erro |

```powershell
git checkout main; git pull --ff-only
git checkout -b feat/fatia-9-t4-documentacao-powershell
```

## 1. Documentação (código)

1. **`README.md`**: hoje é o texto padrão do Quarkus, em inglês. Acrescentar uma seção em português, "Executar localmente com Docker Compose", com:
   - pré-requisitos (Docker Desktop e `openssl`; Java e Maven **não** são necessários);
   - passo a passo em PowerShell e em Bash: gerar as chaves, copiar `docker/ambiente.env.example` para `docker/ambiente.env`, `docker compose up --build`;
   - tabela de portas e URLs: `8080` (API de produção), `8081` (`api-dev` com Swagger UI), `8025` (caixa do Mailpit);
   - como usar o perfil dev (`docker compose --profile dev up --build`) e o que ele acrescenta;
   - como parar (`down`), como zerar os dados (`down -v`) e que os e-mails do Mailpit não persistem;
   - **por que as variáveis ficam em `docker/ambiente.env` e não em um `.env` na raiz** (o Quarkus lê o `.env` do diretório atual e ele sequestraria o `./mvnw test` e o `quarkus:dev`);
   - como rodar o teste de fumaça (`--rapido`, `--dev`).
2. **`CLAUDE.md`, seção 3 (Comandos)**: a linha de comando do compose e do teste de fumaça; registrar que `ADMIN_EMAIL` e `ADMIN_SENHA_INICIAL` são **obrigatórias** para subir fora de `dev`/`test`.

## 2. Equivalentes PowerShell (código)

**`docker/gerar-chaves.ps1`**: mesmo comportamento do `.sh`: gera `docker/chaves/privateKey.pem` (PKCS#8) e `publicKey.pem`; se já existirem, avisa e sai com código 0; `-Forcar` gera outro par.

**`docker/teste-fumaca.ps1`**: mesmos checks, mesmos nomes de seção e mesmo resumo final, com os parâmetros `-Rapido` e `-Dev`. Paridade esperada:

| Check | Seção | `.sh` | `.ps1` deve dar |
|---|---|---|---|
| Serviços `healthy`, `/q/openapi` `200` | D1 | sim | igual |
| Swagger UI e simulação `404`; contrato sem `simular-confirmacao` | D2, D3 | sim | igual |
| Login do ADMIN | D5 | sim | igual |
| MFA de ponta a ponta com o código lido no Mailpit; código fora dos logs | D4 | sim | igual |
| `api-dev` (`-Dev`) | D6 | sim | igual |
| Sem chave de dev na imagem; assinatura do token | D9 | sim | igual |
| Persistência e `down -v` | D7 | sim | igual |
| Chaves ausentes; `503` com Mailpit parado; sem `MFA_SEGREDO` | D8, MFA, D10 | sim | igual |

Armadilhas conhecidas do Windows PowerShell 5.1 (a versão do seu PC):
- `curl` é alias de `Invoke-WebRequest`; para o código HTTP sem exceção em `4xx`/`5xx`, usar `curl.exe`.
- `Invoke-WebRequest` **lança exceção** em `4xx`/`5xx` (e o `-SkipHttpErrorCheck` só existe no PowerShell 7).
- Gravar arquivos com `-Encoding utf8` e sem BOM onde o contêiner vai ler; chaves em LF.
- Caminhos do host nunca devem ser passados à aplicação (ela roda dentro do contêiner).

```powershell
powershell -NoProfile -Command "[System.Management.Automation.Language.Parser]::ParseFile('docker/teste-fumaca.ps1',[ref]$null,[ref]$e) | Out-Null; $e"   # sem erros de sintaxe
```

- [ ] `README.md` com a seção nova, em português
- [ ] `CLAUDE.md` seção 3 atualizada
- [ ] `docker/gerar-chaves.ps1` e `docker/teste-fumaca.ps1` sem erro de sintaxe

## 3. Máquina limpa, no PowerShell

Simule quem acabou de clonar. **Use um diretório novo**, para não aproveitar `docker/ambiente.env`, `docker/chaves/` nem imagens da sua árvore de trabalho:

```powershell
git clone https://github.com/juliherms/delivery-app-api $env:TEMP\delivery-limpo
cd $env:TEMP\delivery-limpo
git checkout feat/fatia-9-t4-documentacao-powershell        # ou a main, depois do merge

docker compose down -v 2>$null; docker image rm delivery-app-api:local delivery-app-api:local-dev 2>$null

.\docker\gerar-chaves.ps1
Copy-Item docker\ambiente.env.example docker\ambiente.env
Measure-Command { docker compose up --build -d --wait } | Select-Object TotalMinutes
docker compose ps
```

Esperado: `postgres`, `mailpit` e `api` `healthy`; `verificar-chaves` `Exited (0)`.

Anote **dois tempos**: o do primeiro build (sem cache do Maven) e o de um segundo `docker compose up --build` depois de alterar um arquivo qualquer em `src/` (com cache). A diferença entre os dois mostra se o cache do Maven está valendo.

- [ ] Pilha saudável a partir de um clone novo, seguindo só o README
- [ ] Tempo do primeiro build: ______ min; do segundo: ______ min

## 4. Teste de fumaça em PowerShell

```powershell
.\docker\teste-fumaca.ps1 -Rapido          # esperado: 23 ok, 0 falha(s), 1 pulado(s)
docker compose --profile dev up --build -d --wait
.\docker\teste-fumaca.ps1 -Dev             # esperado: 48 ok, 0 falha(s), 0 pulado(s)
```

Os números vêm das execuções em Bash dos T1 a T3. Se o `.ps1` divergir, **a divergência é o achado**: confira se o check ou o script está errado antes de ajustar o número.

- [ ] `-Rapido` sem falhas
- [ ] `-Dev` completo sem falhas (inclui reiniciar a pilha, D7, D8 e D10)
- [ ] Nenhum check `[PULOU]` além do esperado

## 5. Swagger UI da `api-dev` (navegador)

Com o perfil dev de pé:

1. Abrir http://localhost:8081/q/swagger-ui/.
2. Obter um JWT do ADMIN (`POST /api/v1/auth/login` com `ADMIN_EMAIL` e `ADMIN_SENHA_INICIAL` de `docker/ambiente.env`, pelo próprio "Try it out").
3. **Authorize**: colar só o token, sem o prefixo `Bearer`.
4. **Recarregar a página (F5)** e abrir o **Authorize** de novo.
5. Em `GET /restaurantes`, **Try it out** e **Execute**.
6. Em `POST /pedidos`, conferir os três exemplos (`dinheiro`, `pix` e `cartao`; o cartão termina em `1111`).
7. Abrir `POST /auth/login` e conferir as duas formas de resposta (`oneOf`).

Conferir também que a `api` de produção **não** oferece isto: http://localhost:8080/q/swagger-ui/ deve dar `404`.

- [ ] O token continua preenchido depois do F5
- [ ] `GET /restaurantes` devolve `200` pelo "Try it out", no caminho `/api/v1/...`
- [ ] Exemplos do `POST /pedidos` e `oneOf` do login visíveis
- [ ] `localhost:8080/q/swagger-ui/` dá `404`

## 6. Caixa do Mailpit (navegador)

1. No Swagger UI da `api-dev`, `POST /clientes` com os exemplos fictícios do próprio contrato (CPF e e-mail de exemplo; trocar o e-mail por um novo se já existir).
2. `POST /auth/login` com esse cliente: resposta `200` com `desafio` e `expiraEm`.
3. Abrir http://localhost:8025 e ler o e-mail "Seu código de acesso".
4. `POST /auth/mfa/verificar` com `desafio` e o código lido: resposta `200` com o token.
5. Repetir o `POST /auth/login` e tentar um código errado: resposta `401`.

- [ ] O código do e-mail confere com o aceito por `/auth/mfa/verificar`
- [ ] Código errado devolve `401` genérico
- [ ] Na caixa web aparece só um e-mail por login (não dois)

## 7. Persistência e limpeza

```powershell
docker compose --profile dev down        # preserva os dados
docker compose --profile dev up -d --wait
# repetir o cadastro do passo 6 com o mesmo CPF: esperado 409 (o dado persistiu)
docker compose --profile dev down -v     # zera os dados e o volume
docker compose --profile dev up -d --wait
# repetir o cadastro: esperado 201
```

- [ ] `down` preserva os dados (`409` no cadastro repetido)
- [ ] `down -v` zera (`201` de novo)

## 8. Regressões que o compose poderia causar

1. **`./mvnw test` e `./mvnw quarkus:dev` continuam funcionando com `docker/ambiente.env` presente** (foi o bug do T1: um `.env` na raiz quebrava os dois). Na sua árvore de trabalho, **com a pilha do compose parada** (os testes sobem o próprio PostgreSQL):
   ```powershell
   ./mvnw test        # esperado: 671 testes, 0 falhas
   ```
2. **Nada sensível no git**: `git status` não mostra `docker/ambiente.env`, `docker/chaves/` nem `*.pem`.
3. **Porta ocupada**: com algo escutando em `8080`, o `docker compose up` falha com mensagem de porta em uso (não deixa a pilha pela metade). Anote a mensagem que o Docker Desktop mostra e se o README orienta o que fazer.
4. **Docker parado**: com o Docker Desktop fechado, o `gerar-chaves.ps1` ainda funciona (não depende do Docker) e o `docker compose up` falha com erro de conexão claro.
5. **Chaves já existentes**: rodar `.\docker\gerar-chaves.ps1` uma segunda vez avisa e **não** troca o par (um par novo invalidaria os tokens e confundiria quem já subiu a pilha).

- [ ] `./mvnw test` verde com `docker/ambiente.env` presente
- [ ] `git status` limpo de segredos
- [ ] Mensagens de porta ocupada e de Docker parado compreensíveis
- [ ] `gerar-chaves.ps1` idempotente

## 9. Fechamento

1. Commit, push e PR com `Closes #42` e `Refs #38`.
2. Confirmar as **três decisões em aberto** da spec (a spec as registra com um padrão assumido); registrar a resposta no #38:
   - publicar a porta `5432` do PostgreSQL no host? (padrão: **não**; use `docker compose exec postgres psql -U delivery -d delivery`);
   - rodar o teste de fumaça no `mvn verify`? (padrão: **não**; exige Docker e demora);
   - PIX auto-aprovado também no `api-dev`? (padrão: **sim**).
3. Marcar o #42 no checklist do #38 e, com todas as US-1 a US-6 atendidas, **fechar o #38**.
4. Remover o clone temporário: `Remove-Item -Recurse -Force $env:TEMP\delivery-limpo` (confira o caminho antes de rodar).

## Evidência a devolver

| Item | Onde |
|---|---|
| Saída de `teste-fumaca.ps1 -Rapido` e `-Dev` | comentário no #42 |
| Tempos do primeiro e do segundo build | comentário no #42 |
| Capturas: Swagger UI autenticado depois do F5; caixa do Mailpit com o código | comentário no #42 (sem dado pessoal) |
| `docker compose ps` com e sem o perfil dev | comentário no #42 |
| `./mvnw test` verde e `git status` limpo | comentário no #42 |

## O que este roteiro não cobre

- Linux e macOS: os scripts Bash foram exercitados só no Git Bash do Windows.
- Docker Desktop com WSL2 desativado, ou Docker Engine sem Desktop.
- Desempenho e consumo de memória sob carga.
- O PowerShell 7: o alvo é o 5.1 que vem com o Windows; se o seu `.ps1` rodar nos dois, ótimo, mas só o 5.1 é exigido.
