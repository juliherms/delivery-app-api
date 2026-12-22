# Fatia 9 — Docker Compose para executar a API localmente

**Status: PRONTO PARA IMPLEMENTAÇÃO**, salvo as três decisões em aberto no fim (todas com padrão assumido). As decisões de escopo foram fechadas no alinhamento e as suposições técnicas A1 a A4 foram confirmadas por um experimento (seção "Resultado do spike").

Depende das fatias 1 a 8 (mergeadas). Não altera regra de negócio nem contrato da API.

## Problema e resultado

Hoje, para rodar a API no PC é preciso ter Java 21 e Maven, e usar `./mvnw quarkus:dev` (o Dev Services sobe o PostgreSQL). Não há como ver a aplicação **como ela é em produção** (perfil `prod`, jar empacotado) sem montar tudo à mão: o perfil `prod` não tem datasource, exige `MFA_SEGREDO` e não tem SMTP, então o login do cliente devolveria `503`. O único Dockerfile do repositório (`src/main/docker/Dockerfile.jvm`, gerado pelo Quarkus) exige um `package` prévio e usa base Java 25.

Ao fim desta fatia: quem tem só Docker roda `docker compose up --build` e obtém a API em `http://localhost:8080`, o PostgreSQL 16 e uma caixa de e-mail de teste (Mailpit) onde lê o código de acesso da MFA. Um perfil opcional do compose sobe a mesma API com Swagger UI e a rota de simulação do PIX. O ensaio do roteiro do #27 (produção sem Swagger UI e sem `simular-confirmacao`) passa a ser reproduzível em um comando.

## User stories

1. **US-1** — Como desenvolvedor, subo a API e o banco com `docker compose up --build`, sem Java nem Maven instalados, e a API responde em `localhost:8080`.
2. **US-2** — Como desenvolvedor, rodo a API **no perfil de produção** e confirmo que ela se comporta como em produção: contrato em `/q/openapi`, sem Swagger UI (`404`) e sem `simular-confirmacao`.
3. **US-3** — Como desenvolvedor, faço o fluxo completo do cliente (cadastro, login com MFA, pedido) localmente: o código de acesso chega à caixa do Mailpit em `localhost:8025`.
4. **US-4** — Como desenvolvedor, subo com `--profile dev` uma API com Swagger UI e a rota de simulação do PIX, para explorar a API pelo navegador.
5. **US-5** — Como desenvolvedor, não preciso gerar nem copiar chaves à mão: um passo documentado gera um par JWT **só do compose**, fora do git.
6. **US-6** — Como desenvolvedor, os dados do banco sobrevivem a `docker compose down` e podem ser zerados de propósito com `docker compose down -v`.

## Decisões e escopo

**Serviços do compose**

| Serviço | Perfil do compose | O que faz |
|---|---|---|
| `postgres` | (sempre) | PostgreSQL 16, volume nomeado, `healthcheck` com `pg_isready` |
| `mailpit` | (sempre) | SMTP de teste na porta `1025` (interna) e caixa web em `8025` |
| `api` | (sempre) | Jar de produção (perfil `prod`), porta `8080`, depende de `postgres` saudável |
| `api-dev` | `dev` | Mesma aplicação empacotada para dev: Swagger UI e `simular-confirmacao`; porta `8081` para poder coexistir com `api` |

**Build:** um `Dockerfile` multi-stage novo, na raiz (estágio de build com Maven e JDK 21; estágio de execução só com JRE 21). Um `ARG` escolhe o perfil de empacotamento (`prod` por padrão, `dev` para o `api-dev`). O `src/main/docker/Dockerfile.jvm` gerado pelo Quarkus **não é alterado**. Um `Dockerfile.dockerignore` (o BuildKit o prefere para o `Dockerfile` da raiz) deixa entrar no contexto só `pom.xml` e `src`, **sem** `*.pem`; o `.dockerignore` existente (que ignora tudo menos `target/`) continua servindo ao `Dockerfile.jvm`.

**Configuração por variáveis de ambiente.** Um `docker/ambiente.env.example` versionado lista as variáveis; o `docker/ambiente.env` real (copiado do exemplo e lido pelo compose por `env_file`) fica no `.gitignore`. **Não** é um `.env` na raiz: o Quarkus lê qualquer `.env` do diretório atual como configuração, e um com a URL do banco do compose (host `postgres`) sequestra o `./mvnw test` e o `quarkus:dev` (achado do T1: `UnknownHostException: postgres`). Nada de segredo real: valores de teste.

| Variável | Uso |
|---|---|
| `QUARKUS_DATASOURCE_JDBC_URL`, `QUARKUS_DATASOURCE_USERNAME`, `QUARKUS_DATASOURCE_PASSWORD` | datasource do perfil `prod` (hoje inexistente) e do `api-dev` (desliga o Dev Services) |
| `POSTGRES_USER`, `POSTGRES_PASSWORD` | credenciais com que o serviço `postgres` cria o banco; iguais às de `QUARKUS_DATASOURCE_USERNAME` e `PASSWORD` |
| `MFA_SEGREDO` | obrigatório em `prod`; valor só de teste |
| `ADMIN_EMAIL`, `ADMIN_SENHA_INICIAL` | cria o ADMIN inicial na primeira subida |
| `QUARKUS_MAILER_HOST=mailpit`, `QUARKUS_MAILER_PORT=1025`, `QUARKUS_MAILER_START_TLS=DISABLED` | SMTP do Mailpit |

Nenhuma propriedade de `application.properties` é alterada para o compose; tudo entra por ambiente.

**Chaves JWT.** Um script (`docker/gerar-chaves.sh`, com equivalente para PowerShell) gera um par RSA em `docker/chaves/`, ignorada pelo git, e o compose a monta somente leitura nos dois serviços da API apontando `mp.jwt.verify.publickey.location` e `smallrye.jwt.sign.key.location` para ela por ambiente. O par de `src/main/resources/` **não** é copiado para a imagem do compose nem montado. Se o par do compose não existir, o `docker compose up` falha com uma mensagem que manda rodar o script (não gera chave em silêncio).

**Ordem de subida e saúde.** `api` espera o `postgres` saudável. O `healthcheck` da API usa `GET /q/openapi` (o `pom.xml` não tem `quarkus-smallrye-health`, apesar de o CLAUDE.md citar `/q/health`; **não** se adiciona dependência nesta fatia).

**Dados.** Volume nomeado para o PostgreSQL; `down` preserva, `down -v` zera. O Flyway migra na subida (`migrate-at-start`).

**Fora do escopo:** pipeline de CI e deploy; banco ou SMTP reais; hot reload no contêiner; alterar o `/q/health` no CLAUDE.md; TLS; mais de uma instância da API (o stream SSE é em memória por instância, limitação já conhecida).

## Resultado do spike (suposições A1 a A4)

Experimento descartável, feito em uma cópia do repositório fora do projeto: dois `uber-jar` (um empacotado com `-Dquarkus.profile=dev -Dquarkus.swagger-ui.always-include=true`, outro padrão), executados no Windows com `java -jar` contra um PostgreSQL 16 e um Mailpit em contêiner, com um par RSA gerado só para o teste e configuração apenas por variáveis de ambiente.

| # | Suposição | Resultado | Observação |
|---|---|---|---|
| A1 | Jar empacotado com perfil `dev` + `always-include` tem Swagger UI e `simular-confirmacao` | **Confirmada** | `/q/openapi` contém `simular-confirmacao` (1 ocorrência); a rota existe (`401` sem token); `/q/swagger-ui` dá `302` e `/q/swagger-ui/` dá `200`. Controle: o jar padrão tem 0 ocorrências e `404` nas duas URLs do Swagger UI. |
| A2 | No `api-dev`, o datasource por ambiente basta; não há Dev Services no jar | **Confirmada** | O Dev Services não existe no jar empacotado (só no modo `quarkus:dev`). Sem URL de banco a aplicação **não sobe**, com a mensagem "Datasource '<default>' was deactivated automatically because its URL is not set". |
| A3 | `QUARKUS_MAILER_MOCK=false` por ambiente vence o `%dev.quarkus.mailer.mock=true` | **Confirmada** | Com a variável: o login de cliente devolve `200 { desafio }` e o Mailpit recebe 1 e-mail. Controle sem a variável (mock do `dev` ligado): o login também devolve `200`, mas o Mailpit recebe **0** e-mails, o caso "parece funcionar e o código nunca chega" do exemplo D6. |
| A4 | As chaves por `file:` valem e não são sobrescritas pelas do classpath | **Confirmada** | O token do ADMIN, nos dois jars, tem assinatura verificada com a chave pública do experimento e **falha** na verificação com a chave de dev que está dentro do jar. |

**Achados que mudam a implementação**

- **`ADMIN_EMAIL` e `ADMIN_SENHA_INICIAL` são obrigatórias de fato.** Sem elas a aplicação não sobe em nenhum perfil (`Failed to load config value ... delivery.admin.email`), porque `${ADMIN_EMAIL:}` resolve para texto vazio. O `.env.example` e o compose precisam sempre defini-las.
- **O caminho de chave usa o formato do sistema do processo.** No contêiner Linux, `file:/chaves/publicKey.pem` funciona; o `/c/Users/...` do Git Bash não é aceito pelo Java no Windows (`SRJWT02003: ... is invalid`). Como o Java roda dentro do contêiner, o problema não ocorre, mas o script de fumaça não deve passar caminhos do host à aplicação.
- **O jar de produção do experimento continha o `privateKey.pem` de dev** (o repositório copiado tinha o arquivo). Por isso o `Dockerfile.dockerignore` do build deve excluir `*.pem`; a verificação D9 continua necessária.
- **Swagger UI:** `/q/swagger-ui` redireciona (`302`) para `/q/swagger-ui/`; o `healthcheck` e o script devem seguir o redirecionamento ou usar a URL com barra.

**Limites do experimento**

- Rodou em JVM no Windows, **não dentro de um contêiner**; portanto não valida o `Dockerfile` multi-stage, a rede entre contêineres (`mailpit`, `postgres`) nem a ordem de subida. Isso fica para os critérios D1 a D10.
- Não executou o PIX nem o `simular-confirmacao` com token; só confirmou que a rota existe.
- A primeira tentativa falhou por erros do próprio experimento (porta passada como argumento da aplicação em vez de propriedade da JVM; caminho em formato do Git Bash; CPF repetido entre rodadas); foram corrigidos e as rodadas finais foram refeitas do zero, com o banco limpo.

## Exemplos de aceitação

| # | Entrada / ação | Esperado |
|---|---|---|
| D1 | Máquina sem Java/Maven, com `docker/ambiente.env` e chaves geradas: `docker compose up --build` | `postgres`, `mailpit` e `api` ficam `healthy`; `GET http://localhost:8080/q/openapi` devolve `200` |
| D2 | `GET /q/swagger-ui` e `POST /api/v1/pagamentos/{codigo}/simular-confirmacao` na `api` (porta 8080) | ambos `404` |
| D3 | `GET /q/openapi?format=json` na `api` | não contém `simular-confirmacao` |
| D4 | Cadastro de cliente → `POST /auth/login` | `200 { desafio, expiraEm }`; o Mailpit (`GET localhost:8025/api/v1/messages`) tem 1 e-mail com um código de 6 dígitos; `POST /auth/mfa/verificar` com ele devolve o token |
| D5 | Login do ADMIN com `ADMIN_EMAIL`/`ADMIN_SENHA_INICIAL` | `200` com token (sem MFA) |
| D6 | `docker compose --profile dev up --build`, depois `GET localhost:8081/q/swagger-ui` e o login de cliente na `api-dev` | Swagger UI responde; o e-mail do código também aparece no Mailpit (**onde implementações divergem**: com o mock de `dev` ligado o e-mail some e o login parece funcionar sem nunca entregar o código) |
| D7 | Criar um cliente, `docker compose down`, `docker compose up` | o cliente continua existindo; com `down -v` não existe mais |
| D8 | `docker compose up` sem rodar o script de chaves | falha com mensagem que cita `docker/gerar-chaves` e **não** cria chave sozinha |
| D9 | Procurar `*.pem`, `docker/ambiente.env` e `target/` no contexto de build e nas camadas da imagem | nenhum entra (principalmente `src/main/resources/privateKey.pem`) |
| D10 | Subir sem `MFA_SEGREDO` | a `api` não sobe e o log cita a propriedade `delivery.mfa.segredo` (comportamento já existente, só conferido; a mensagem não traz o nome da variável `MFA_SEGREDO`) |

**Caso em que implementações divergem (D9/A4):** copiar o repositório inteiro para a imagem faz a chave privada de dev entrar nas camadas e o classpath do jar passar a ter um par que não é o do compose. A imagem "funciona", mas assina com a chave errada ou vaza a de dev. O critério é que só o par do compose assina e valida.

## Verificação

| Comportamento | Interface pública | O que pega | O que não pega |
|---|---|---|---|
| D1 a D5, D7, D8, D10 | `docker compose` + script de fumaça com `curl` (`docker/teste-fumaca.sh` e `.ps1`), que sobe, confere e derruba | `up` quebrado, banco sem migrar, variável faltando, e-mail não entregue, volume não persistindo | desempenho, outro sistema operacional |
| D2/D3 (produção sem Swagger UI nem simulação) | mesmo script, em `api` | `always-include` ou perfil errado no build de produção | — |
| D6 (`api-dev`) | mesmo script, com `--profile dev` | A1 a A3 falhando | uso visual do Swagger UI |
| D9 (nada sensível na imagem) | `docker build` + `docker history`/`docker run ... find / -name '*.pem'` listado no script | chave de dev ou `docker/ambiente.env` dentro da imagem | segredo que já estivesse no código |
| `./mvnw test` continua verde | suíte existente | regressão na aplicação por mudar o build | — |

**Runtime e humano restantes:** o script usa `curl` e `docker`, então roda no Git Bash e em CI futuro, mas o equivalente PowerShell precisa ser exercitado no Windows (o PC do usuário). Abrir o Swagger UI no navegador e ler o e-mail na caixa web do Mailpit é conferência visual, fora do script.

## Padrões assumidos (não bloqueiam)

- Imagens: `postgres:16` (igual ao Dev Services), `axllent/mailpit` (versão fixa a escolher na implementação) e uma imagem JRE 21 (por exemplo, Eclipse Temurin).
- Portas: `8080` (`api`), `8081` (`api-dev`), `5432` do `postgres` **não** publicada por padrão (só a rede interna do compose), `8025` (Mailpit web).
- Documentação de uso: uma seção no `README.md` e a linha de comando no CLAUDE.md (seção 3) quando implementado.

## Decisões em aberto

1. **Publicar a porta `5432` do PostgreSQL** no host para inspecionar o banco com um cliente SQL? Padrão assumido: não, para não conflitar com um PostgreSQL local; basta um `docker compose exec postgres psql`.
2. **Executar o script de fumaça também no `mvn verify`?** Padrão assumido: não; é manual ou de CI futuro, porque exige Docker e demora.
3. **O `api-dev` aprova o PIX sozinho?** Hoje `delivery.pix.aprovacao-automatica=true` vale em todos os perfis. Padrão assumido: manter, e o `simular-confirmacao` é conveniência extra.
