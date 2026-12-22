# Fatia 8 — Documentação OpenAPI e Swagger UI

**Status: PRONTO PARA IMPLEMENTAÇÃO**, a partir do merge do PR #20 (T1 da fatia 7). As decisões bloqueantes foram resolvidas no alinhamento. Os padrões assumidos e os nomes de propriedade a confirmar estão na seção final.

Depende das fatias 1 a 6 e do T1 da fatia 7 (`/auth/mfa/verificar`). O `/auth/mfa/reenviar`, quando o T3 da fatia 7 o criar, já deve nascer documentado (ver "Decisões e escopo").

## Problema e resultado

A API tem 14 resources e 44 endpoints (43 em produção, sem a simulação de PIX), mas **não tem nenhum contrato publicado**: o CLAUDE.md cita `quarkus-smallrye-openapi` e o Swagger UI, porém o `pom.xml` não tem a dependência e o código não tem anotação OpenAPI. Quem integra (front-end, parceiros) precisa ler o código para saber rotas, perfis e erros.

Ao fim desta fatia: o contrato OpenAPI cobre **todos os domínios**, em português, com tags, esquema Bearer JWT, erros RFC 7807 e exemplos nos DTOs principais; o Swagger UI funciona em `dev` e `test`; o contrato em JSON fica disponível em todos os perfis; e um teste impede que a documentação envelheça.

Fora desta fatia: geração de SDK ou cliente, publicação em portal, versionamento do contrato, `quarkus-smallrye-health` (também listado no CLAUDE.md e ausente do pom, é outro assunto) e descrever regras de negócio por extenso em cada endpoint.

## User stories

1. **US-1** — Como integrador, abro `/q/openapi` e vejo todos os endpoints da API, com o prefixo `/api/v1`, agrupados por domínio.
2. **US-2** — Como integrador, vejo em cada endpoint um resumo em português, o corpo, os parâmetros e as respostas de sucesso.
3. **US-3** — Como integrador, vejo quais endpoints exigem token e qual perfil pode chamá-los; os públicos aparecem sem exigência.
4. **US-4** — Como integrador, vejo os erros padrão (Problem Details) de cada endpoint e os erros de regra (`409`, `422`, `429`, `503`) só onde ocorrem.
5. **US-5** — Como integrador, entendo as respostas fora do padrão: o login (token **ou** desafio da MFA) e o acompanhamento por SSE.
6. **US-6** — Como desenvolvedor, uso o Swagger UI em `dev`/`test` e autentico uma vez com o JWT, sem repetir a cada recarga.
7. **US-7** — Como mantenedor, um endpoint novo sem documentação mínima **quebra o build**.
8. **US-8** — Como operador, o Swagger UI não existe em produção, e a rota de simulação do PIX não aparece no contrato de produção.

## Decisões e escopo

**Dependência:** `quarkus-smallrye-openapi` (já listada no CLAUDE.md, seção 2). Nenhuma outra dependência nova.

**Metadados:** título "Delivery API"; descrição curta em pt-BR; versão lida do `pom.xml`; **sem** contato nem licença (nada a publicar). Servidor relativo, com o prefixo `/api/v1` presente nos caminhos do documento.

**Tags por domínio** (uma por resource, com descrição em português), na ordem: Autenticação, Clientes, Restaurantes (público), Cardápio do restaurante, Pedidos (cliente), Acompanhamento, Pedidos do restaurante, Entregadores, Entregas, Pagamentos, Admin (restaurantes, entregadores, pedidos). A divisão exata é do implementador; a regra é **todo endpoint tem pelo menos uma tag**.

**Resumo:** `@Operation(summary = ...)` em **todos** os endpoints, em português, no imperativo curto ("Cria um pedido e o pagamento"). Descrição longa só onde o resumo não basta.

**Segurança:** esquema Bearer JWT declarado. O `@RolesAllowed` vira exigência de segurança automaticamente (os papéis aparecem no documento); `@PermitAll` aparece sem exigência. A UI guarda o token entre recargas.

**Erros padrão por filtro único (`OASFilter`)**, pela estrutura do endpoint, sem repetir anotação:
- `400` quando há corpo, ou parâmetro de query com restrição (ex.: `page >= 0`);
- `401` e `403` quando o endpoint é protegido;
- `404` quando há parâmetro de caminho, ou parâmetro de query que não é texto puro (inteiro, UUID, enum...): neste framework, um valor que não converte (ex.: `page=abc`, `categoria=xyz`, `status=XYZ`) resulta em `404`, não em `400`.

`400` e `404` com o schema `ProblemDetails` e o tipo `application/problem+json`. **Correção descoberta no T1:** o `401` (sem token ou token inválido) e o `403` (papel errado) vêm da camada de segurança do Quarkus e a API os devolve **sem corpo e sem content-type**; o contrato os documenta sem corpo (um contrato que prometesse Problem Details mentiria), e o teste compara contrato e resposta real. O `401` do login e da MFA é de negócio e tem Problem Details. Se um dia a API passar a devolver Problem Details também no `401`/`403`, é uma mudança de comportamento (ticket próprio) e o filtro acompanha.

**Erros de regra (`409`, `422`, `429`, `503`)** são anotados à mão, apenas nos endpoints que os devolvem segundo o CLAUDE.md e as specs 01 a 07 (cadastros, criação e cancelamento de pedido, ações de restaurante e entrega, admin, login/MFA).

**Exceções manuais:**
- `POST /auth/login`: `oneOf` entre `LoginResponse` (`token`, `expiresIn`) e `DesafioResponse` (`desafio`, `expiraEm`), com a regra: cliente recebe o desafio, os demais o token.
- `GET /pedidos/{codigo}/acompanhamento`: `text/event-stream`, descrição do evento `status` e dos campos de `EstadoAtual` e `Transicao` (`statusAnterior`, `statusNovo`, `alteradoPor`, `motivo`, `alteradoEm`, `entregador`), e do fechamento do stream em `ENTREGUE`/`CANCELADO`.
- `Pagina<T>`: schemas nomeados por tipo (ex.: `PaginaPedidoResumoResponse`), nunca `Pagina` genérico nem `T`.

**Exemplos** (`@Schema(example = ...)`) só nos DTOs principais: `CriarPedidoRequest` (dinheiro, PIX e cartão), `CadastrarClienteRequest`, `CadastrarEntregadorRequest`, `CadastrarRestauranteRequest`, `CartaoRequest`, `PedidoResponse`. Todos com dados **fictícios** (CPF e CNPJ de exemplo, e-mail `@exemplo.com`, cartão de teste que **não** termina em `0000`).

**Exposição:** o contrato `/q/openapi` fica disponível em todos os perfis. O Swagger UI (`/q/swagger-ui`) só em `dev` e `test` (padrão do Quarkus, sem `always-include`). `POST /pagamentos/{codigo}/simular-confirmacao` já é `@IfBuildProfile({dev,test})`; não deve aparecer no contrato de produção.

**Teste-guarda** (`@QuarkusTest` lendo `/q/openapi`). Falha se:
- uma operação não tem resumo ou tag;
- um endpoint protegido não declara `401` e `403`;
- o conjunto de operações do documento difere do conjunto de métodos JAX-RS do código;
- um schema expõe campo proibido (`senhaHash`, número completo ou CVV de cartão nas respostas).

**CLAUDE.md** (atualizado nesta fatia, na branch dela): seção 2 passa a refletir a dependência no pom, a seção 3 mantém o link do Swagger e acrescenta o `/q/openapi`, e a seção 12 ganha a regra "todo endpoint novo nasce com resumo, tag e erros documentados; o teste-guarda cobra".

**Sem migration, sem mudança de comportamento da API.** Só documentação e o teste.

## Exemplos de aceitação

| # | Ação | Resultado |
|---|---|---|
| O1 | `GET /q/openapi` (perfil `test`) | `200` com documento OpenAPI 3; `info.title = "Delivery API"` |
| O2 | Ler `paths` do documento | cada caminho começa com `/api/v1`; inclui `/api/v1/pedidos` e `/api/v1/auth/mfa/verificar` |
| O3 | Qualquer operação | tem `summary` em português e ao menos uma `tag` |
| O4 | `POST /api/v1/pedidos` | exige Bearer (papel `CLIENTE`); respostas `201`, `400`, `401`, `403`, `404`, `422`; exemplos para dinheiro, PIX e cartão |
| O5 | `GET /api/v1/restaurantes` e `POST /api/v1/clientes` | sem exigência de segurança |
| O6 | `GET /api/v1/admin/pedidos` | exige o papel `ADMIN` |
| O7 | `POST /api/v1/auth/login` | resposta `200` com `oneOf` de `LoginResponse` e `DesafioResponse` |
| O8 | `GET /api/v1/pedidos/{codigo}/acompanhamento` | resposta `200` com `text/event-stream` e descrição dos eventos |
| O9 | `GET /api/v1/entregas/disponiveis` | schema `PaginaEntregaDisponivelResponse` com `content`, `page`, `size`, `totalElements` |
| O10 | Respostas de erro com corpo (`400`, `404`, `409`, `422`, `429`, `503` e o `401` do login/MFA) | referenciam `ProblemDetails` com `application/problem+json`; o `401`/`403` da camada de segurança aparecem sem corpo |
| O11 | `GET /q/swagger-ui` (perfil `test`) | responde (`200` ou redirecionamento para a página) |
| O12 | Perfil `test`: `POST /api/v1/pagamentos/{codigo}/simular-confirmacao` | aparece no documento (o perfil `test` o inclui) |

**Casos em que implementações plausíveis divergem**
- **O13 (prefixo):** com `quarkus.rest.path=/api/v1`, uma implementação ingênua gera `/pedidos` em vez de `/api/v1/pedidos`, e o "Try it out" bate no caminho errado. Esperado: caminhos com o prefixo.
- **O14 (login):** documentar só `LoginResponse` esconde o desafio; documentar só o desafio esconde o token. Esperado: `oneOf` com os dois.
- **O15 (genérico):** `Pagina<T>` documentada como `Pagina` com `content: object`. Esperado: um schema por tipo concreto, com `content` tipado.
- **O16 (drift):** um endpoint novo sem resumo. Esperado: o teste-guarda falha dizendo qual `método + caminho`. Uma implementação que só checa a contagem total não aponta qual.
- **O17 (vazamento):** `CartaoRequest` aparece como entrada, mas **nenhuma resposta** contém número completo, CVV nem `senhaHash`. Uma implementação que gera schema a partir da entidade JPA vazaria; o teste varre os schemas de resposta.
- **O18 (produção):** o contrato de produção não contém `simular-confirmacao` e o Swagger UI não responde em produção (verificado em runtime, ver abaixo).
- **O19 (erros de regra só onde ocorrem):** `GET /api/v1/clientes/me` não declara `409` nem `422`; `POST /api/v1/pedidos/{codigo}/cancelar` declara `409`. Uma implementação que põe todos os erros em todo endpoint polui o contrato.

## Verificação

| Comportamento | Interface pública | O que o check pega | O que deixa passar |
|---|---|---|---|
| Documento válido e completo, O1 a O10 | `@QuarkusTest` + RestAssured em `/q/openapi` (JSON) | caminho sem prefixo, resumo ou tag faltando, segurança errada, `oneOf` do login, schema de `Pagina`, erro sem `ProblemDetails` | se a UI renderiza bem |
| Cobertura do código (O16) | mesmo teste, comparando com os métodos JAX-RS do código (reflexão) | endpoint novo ou removido sem refletir no documento | — |
| Vazamento nos schemas (O17) | mesmo teste, varrendo `components.schemas` das respostas | campos proibidos | campo sensível com nome novo |
| Swagger UI em `test` (O11) | `@QuarkusTest` + RestAssured em `/q/swagger-ui` | UI ausente | comportamento visual, "Try it out" |
| O teste-guarda realmente falha (O16) | verificação manual por mutação: remover um `@Operation` e ver o teste falhar, depois restaurar | teste-guarda que nunca falha | — |
| Contrato válido OpenAPI 3 | validar `/q/openapi` com um validador (ex.: `swagger-cli validate` ou o editor online) uma vez | documento inconsistente | — |

**Checks humanos ou de runtime restantes (O18 e US-6):**
- Empacotar e subir em produção (`./mvnw package` e `java -jar`, com `MFA_SEGREDO` e demais variáveis): `GET /q/openapi` responde, **não** contém `simular-confirmacao`, e `GET /q/swagger-ui` não responde (`404`).
- Em `dev`: abrir `http://localhost:8080/q/swagger-ui`, autenticar com um JWT, recarregar a página e confirmar que o token permanece, e executar um `GET /restaurantes` pelo "Try it out".
- Conferir visualmente o `POST /pedidos`, o login e o SSE na UI.

## Padrões assumidos (não bloqueiam)

- **Nomes de propriedade do Quarkus a confirmar** no primeiro ticket (por exemplo `quarkus.smallrye-openapi.info-title`, `security-scheme`, `quarkus.swagger-ui.persist-authorization`, e `mp.openapi.filter` para registrar o `OASFilter`). O comportamento esperado é o descrito acima; o nome exato é do implementador.
- **Idioma:** pt-BR em resumos, descrições, tags e exemplos; os nomes de campo seguem o código.
- **Sem contato nem licença** no documento.
- **Os resumos dos endpoints da fatia 7** (`/auth/mfa/*`): o de `verificar` entra nesta fatia; o de `reenviar` é entregue pelo T3 da fatia 7, e o teste-guarda o exige.
- **Ordem das tags** e granularidade (uma tag por resource, ou Admin agrupado) é decisão do implementador.
- **O teste-guarda não cobre a rota de simulação em produção**, porque ela só existe nos perfis `dev` e `test`; a garantia é o `@IfBuildProfile` e o check de runtime acima.
- **Exemplos:** CPF `529.982.247-25` (válido, fictício) e CNPJ de exemplo válido; cartão de teste `4111111111111111` (não termina em `0000`).

## Decisões em aberto

Nenhuma bloqueante. Pontos que podem mudar o esforço, sem mudar o resultado: quais endpoints exatamente declaram `409`/`422` (a lista vem das specs 01 a 07, e o implementador confirma contra o código) e se `Pagina<T>` gera nomes legíveis sem ajuste (o primeiro ticket verifica).
