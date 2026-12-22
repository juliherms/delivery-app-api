# delivery-app-api

This project uses Quarkus, the Supersonic Subatomic Java Framework.

If you want to learn more about Quarkus, please visit its website: <https://quarkus.io/>.

## Executar localmente com Docker Compose

Sobe a API, o PostgreSQL e uma caixa de e-mail de teste (Mailpit) no seu PC, sem instalar Java nem Maven.

### Pré-requisitos

- Docker Desktop (ou Docker Engine com o plugin Compose) em execução, com pelo menos 4 GB de memória.
- `openssl` para gerar as chaves do JWT (o Git for Windows traz um em `C:\Program Files\Git\usr\bin`; o script o encontra sozinho).
- Portas livres: `8080`, `8081` (só com o perfil `dev`) e `8025`.

### Passo a passo

PowerShell:

```powershell
.\docker\gerar-chaves.ps1
Copy-Item docker\ambiente.env.example docker\ambiente.env
docker compose up --build
```

Bash:

```bash
bash docker/gerar-chaves.sh
cp docker/ambiente.env.example docker/ambiente.env
docker compose up --build
```

O primeiro build baixa as dependências do Maven e leva alguns minutos; os seguintes usam cache.
O arquivo `docker/ambiente.env` traz valores só para uso local (senha do banco, segredo da MFA e o ADMIN inicial); troque-os se quiser.
Ele **não** é um `.env` na raiz de propósito: o Quarkus lê qualquer `.env` do diretório atual como configuração, e isso quebraria o `./mvnw test` e o `./mvnw quarkus:dev`.
`ADMIN_EMAIL` e `ADMIN_SENHA_INICIAL` são obrigatórias: sem elas a API não sobe fora de `dev`/`test`.

### Portas e endereços

| Endereço | O que é |
|---|---|
| http://localhost:8080 | API no perfil de produção (`/q/openapi`, `/q/health`; sem Swagger UI) |
| http://localhost:8081/q/swagger-ui/ | `api-dev`: perfil `dev` com Swagger UI e a simulação do PIX (só com `--profile dev`) |
| http://localhost:8025 | Caixa do Mailpit: o código de acesso (MFA) do cliente chega aqui |

O PostgreSQL não é publicado no host. Para consultar: `docker compose exec postgres psql -U delivery -d delivery`.

Para incluir o `api-dev`:

```shell
docker compose --profile dev up --build
```

### Parar e limpar

```shell
docker compose down      # para a pilha e preserva os dados (volume pgdata)
docker compose down -v   # para e apaga os dados
```

Os e-mails do Mailpit não persistem: somem quando o contêiner é recriado.

### Teste de fumaça

Com a pilha de pé (`docker compose up --build -d`):

```powershell
.\docker\teste-fumaca.ps1 -Rapido   # não reinicia a pilha
.\docker\teste-fumaca.ps1 -Dev      # inclui o api-dev e reinicia a pilha (suba antes com --profile dev)
```

Em Bash: `bash docker/teste-fumaca.sh --rapido` e `--dev`. O script sai com código diferente de zero se algo falhar.

## Running the application in dev mode

You can run your application in dev mode that enables live coding using:

```shell script
./mvnw quarkus:dev
```

> **_NOTE:_**  Quarkus now ships with a Dev UI, which is available in dev mode only at <http://localhost:8080/q/dev/>.

## Packaging and running the application

The application can be packaged using:

```shell script
./mvnw package
```

It produces the `quarkus-run.jar` file in the `target/quarkus-app/` directory.
Be aware that it’s not an _über-jar_ as the dependencies are copied into the `target/quarkus-app/lib/` directory.

The application is now runnable using `java -jar target/quarkus-app/quarkus-run.jar`.

If you want to build an _über-jar_, execute the following command:

```shell script
./mvnw package -Dquarkus.package.jar.type=uber-jar
```

The application, packaged as an _über-jar_, is now runnable using `java -jar target/*-runner.jar`.

## Creating a native executable

You can create a native executable using:

```shell script
./mvnw package -Dnative
```

Or, if you don't have GraalVM installed, you can run the native executable build in a container using:

```shell script
./mvnw package -Dnative -Dquarkus.native.container-build=true
```

You can then execute your native executable with: `./target/delivery-app-api-1.0.0-SNAPSHOT-runner`

If you want to learn more about building native executables, please consult <https://quarkus.io/guides/maven-tooling>.

## Related Guides

- REST ([guide](https://quarkus.io/guides/rest)): Build RESTful web services and APIs using Jakarta REST (formerly JAX-RS)
- REST Jackson ([guide](https://quarkus.io/guides/rest#json-serialisation)): Jackson serialization support for Quarkus REST. This extension is not compatible with the quarkus-resteasy extension, or any of the extensions that depend on it

## Provided Code

### REST

Easily start your REST Web Services

[Related guide section...](https://quarkus.io/guides/getting-started-reactive#reactive-jax-rs-resources)
