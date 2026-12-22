# Roteiro de verificação do T6 (#27): guarda estrito e documentação em produção

Fatia 8, spec `docs/specs/08-documentacao-openapi.md`. Pré-requisito: PRs #32 a #36 mergeados (estão) e a `main` atualizada.
Tempo estimado: 30 a 40 minutos. Os passos 1 e 6 são automatizáveis; os demais exigem uma pessoa.

Ao final, anexe no #27: a saída dos comandos, o resultado do validador, as capturas da UI (sem dado pessoal) e o `404` do Swagger UI em produção.

---

## 0. Preparação

```bash
git checkout main && git pull --ff-only
git checkout -b feat/fatia-8-t6-guarda-estrito
```

Tenha o Docker rodando (Dev Services e o PostgreSQL de produção do passo 3 usam contêiner).

## 1. Tornar o guarda estrito (código)

Hoje `OpenApiContratoApiTest.PENDENTES` é `List.of()`. Falta remover a lista de vez:

1. Em `OpenApiContratoApiTest`, apagar a constante `PENDENTES` e passar `List.of()` (ou o parâmetro removido) a `ContratoOpenApi.violacoes(...)`.
2. Se quiser remover o parâmetro `pendentes` de `ContratoOpenApi.violacoes`, ajustar também `ContratoOpenApiGuardaTest` (11 testes sintéticos) e as chamadas.
3. Atualizar o comentário da classe de teste, que ainda cita a lista de pendentes.

Conferir:

```bash
./mvnw test      # esperado: BUILD SUCCESS, 0 falhas
./mvnw verify    # esperado: BUILD SUCCESS
```

- [ ] `./mvnw test` verde
- [ ] `./mvnw verify` verde

## 2. Validar o documento com um validador OpenAPI 3 (uma vez)

Suba em `dev` e salve o contrato:

```bash
./mvnw quarkus:dev          # em outro terminal:
curl -s "http://localhost:8080/q/openapi?format=json" -o openapi.json
```

Valide (qualquer um):

```bash
NPM_CONFIG_USERCONFIG=/dev/null npx @redocly/cli lint --extends minimal openapi.json
# ou
npx swagger-cli validate openapi.json
```

Ou cole o JSON em https://editor.swagger.io.

- [ ] 0 erros. Avisos de `minimal` sobre `operationId` ou `license` são esperados; qualquer erro é defeito do contrato.

> Observação: se o `npx` reclamar de token inválido do npm, use um `NPM_CONFIG_USERCONFIG` apontando para um arquivo vazio. Não altere o `.npmrc` pessoal.

## 3. Produção: contrato sim, Swagger UI não, simulação de PIX não (O18)

Gere o jar e suba um PostgreSQL descartável:

```bash
./mvnw package -DskipTests -Dquarkus.package.jar.type=uber-jar

docker run -d --name pg-prod-t6 -e POSTGRES_PASSWORD=senha -e POSTGRES_DB=delivery -p 5433:5432 postgres:16
```

Chaves JWT: o par de `src/main/resources/` não vai no jar de produção por padrão em alguns ambientes. Se a aplicação reclamar de `publicKey.pem`/`privateKey.pem`, aponte para os arquivos com
`-Dmp.jwt.verify.publickey.location=file:/caminho/publicKey.pem -Dsmallrye.jwt.sign.key.location=file:/caminho/privateKey.pem`.

```bash
export QUARKUS_DATASOURCE_JDBC_URL=jdbc:postgresql://localhost:5433/delivery
export QUARKUS_DATASOURCE_USERNAME=postgres
export QUARKUS_DATASOURCE_PASSWORD=senha
export MFA_SEGREDO=segredo-qualquer-para-este-teste
export ADMIN_EMAIL=admin@exemplo.com
export ADMIN_SENHA_INICIAL=senhaAdmin123
# SMTP: sem servidor real o envio de e-mail falha (503 no login de cliente); isso não afeta este passo.

java -jar target/delivery-app-api-*-runner.jar
```

Em outro terminal:

```bash
curl -s -o /dev/null -w "openapi: %{http_code}\n"    "http://localhost:8080/q/openapi?format=json"
curl -s "http://localhost:8080/q/openapi?format=json" | grep -c "simular-confirmacao"
curl -s -o /dev/null -w "swagger-ui: %{http_code}\n" "http://localhost:8080/q/swagger-ui"
curl -s -o /dev/null -w "pix simular: %{http_code}\n" -X POST "http://localhost:8080/api/v1/pagamentos/3f2b8c1e-5a4d-4e8b-9c3a-1d2e3f4a5b6c/simular-confirmacao"
```

Esperado:

| Comando | Esperado |
|---|---|
| `openapi` | `200` |
| contagem de `simular-confirmacao` | `0` |
| `swagger-ui` | `404` |
| `pix simular` | `404` (a rota não existe em produção) |

Se o `swagger-ui` responder algo diferente de `404`, confira se alguém acrescentou `quarkus.swagger-ui.always-include`.

Limpeza: `Ctrl+C` no jar e `docker rm -f pg-prod-t6`.

- [ ] `/q/openapi` responde `200` em produção
- [ ] `simular-confirmacao` ausente (0 ocorrências)
- [ ] `/q/swagger-ui` devolve `404`
- [ ] A aplicação não sobe sem `MFA_SEGREDO` (opcional: repetir sem a variável e ver a falha de inicialização)

## 4. Swagger UI em `dev`: o token persiste

Com `./mvnw quarkus:dev` rodando:

1. Abrir http://localhost:8080/q/swagger-ui.
2. Obter um JWT do ADMIN de desenvolvimento (`POST /auth/login`; o ADMIN vem do seed ou de `ADMIN_EMAIL`/`ADMIN_SENHA_INICIAL`).
3. Botão **Authorize**: colar só o token, sem o prefixo `Bearer`.
4. **Recarregar a página (F5)** e abrir o **Authorize** de novo.
5. Em `GET /restaurantes`, **Try it out** e **Execute**.

- [ ] O token continua preenchido depois do F5 (`persist-authorization`)
- [ ] `GET /restaurantes` devolve `200` pelo "Try it out", no caminho com prefixo `/api/v1/...`

## 5. Conferência visual na UI

Cada item abaixo é julgamento humano.

| Onde | O que conferir |
|---|---|
| `POST /pedidos` | Três exemplos selecionáveis no corpo (`dinheiro`, `pix`, `cartao`). O cartão de exemplo termina em `1111` e não em `0000`. Aparecem `201` com o cabeçalho `Location`, `404` e `422`. |
| `POST /auth/login` | A resposta `200` mostra as duas formas (`oneOf`): `LoginResponse` (token) e `DesafioResponse` (MFA do cliente). |
| `GET /pedidos/{codigo}/acompanhamento` | A resposta `200` aparece como `text/event-stream`, com a descrição do SSE (evento `status`, fecha em `ENTREGUE`/`CANCELADO`, só `Bearer`, stream em memória). Anote se o "Try it out" não renderiza SSE: é limitação conhecida da UI e a verdade está em `GET /pedidos/{codigo}/status`. |
| Lista de tags | Todas em português, sem endpoint "solto" sem tag. |
| `GET /entregas/disponiveis` | Schema paginado (`content`, `page`, `size`, `totalElements`) e sem dados do cliente. |
| Respostas `401`/`403` | Descritas como "sem corpo" (é o comportamento real da camada de segurança). |

- [ ] `POST /pedidos` com os três exemplos
- [ ] Login com `oneOf`
- [ ] SSE como `text/event-stream`
- [ ] Tags e resumos em português

## 6. Dados sensíveis e exemplos

Com o `openapi.json` do passo 2:

```bash
grep -iE "senhaHash|\"cvv\"|numeroCompleto" openapi.json   # esperado: só dentro de schemas de ENTRADA (CartaoRequest.cvv, senha nos cadastros)
grep -oE "[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+" openapi.json | sort -u   # esperado: só @exemplo.com
```

- [ ] Nenhum e-mail real, só `@exemplo.com`
- [ ] CPF/CNPJ/cartão de exemplo são os fictícios de teste (`529.982.247-25`, `11.222.333/0001-81`, `4111111111111111`)
- [ ] Nenhuma **resposta** traz `senhaHash`, número completo do cartão nem CVV (o teste-guarda já varre isto; aqui é conferência por olho)

## 7. Mutação manual no guarda estrito

1. Em qualquer Resource, apagar um `@Operation(summary = ...)`, por exemplo o de `AdminPedidoResource.cancelar`.
2. Rodar `./mvnw test -Dtest=OpenApiContratoApiTest`.
3. Esperado: falha dizendo `POST /api/v1/admin/pedidos/{codigo}/cancelar: sem resumo (summary)`.
4. Restaurar o arquivo (`git restore <arquivo>`) e rodar de novo: verde.

- [ ] O guarda falhou apontando o `método + caminho`
- [ ] Verde depois de restaurar

## 8. Fechamento

- Atualizar o CLAUDE.md se algo mudou (por exemplo, se o passo 3 revelou variável de ambiente obrigatória que não está documentada).
- Commit, push e PR com `Closes #27` e `Refs #21`. Depois, fechar a #21 (parent) se todos os critérios das US-1 a US-8 estiverem atendidos.
- Pendência separada, de outra fatia: T6 da fatia 7 (#19), com SMTP real e `MFA_SEGREDO` obrigatório em produção.

## O que este roteiro não cobre

- Teste de carga ou segurança do `/q/openapi` público (o contrato é público por decisão da spec).
- Renderização em outros visualizadores (Redoc, Postman): o validador do passo 2 só garante o documento válido.
