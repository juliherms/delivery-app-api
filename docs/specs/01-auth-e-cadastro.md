# Fatia 1 — Autenticação e cadastro de usuários

**Status: PRONTO PARA IMPLEMENTAÇÃO.** As decisões bloqueantes foram resolvidas (seção final).

## Problema e resultado

Hoje a API não tem usuários nem login. Cliente, entregador e restaurante precisam se cadastrar e autenticar, e o Admin precisa existir desde o início para aprovar restaurantes e entregadores nas fatias seguintes. Ao fim desta fatia, os três perfis se cadastram, fazem login e recebem um JWT, e o Admin inicial existe sem cadastro público.

## User stories

1. **US-1** — Como visitante, cadastro-me como **cliente** com dados pessoais e um endereço.
2. **US-2** — Como visitante, cadastro-me como **entregador**, ficando pendente de aprovação.
3. **US-3** — Como visitante, cadastro o meu **restaurante** e o dono, ficando pendente de aprovação.
4. **US-4** — Como usuário cadastrado e ativo, faço **login** e recebo um JWT.
5. **US-5** — Como operador da plataforma, tenho um **Admin inicial** criado na inicialização, sem endpoint público de criação.
6. **US-6** — Como cliente autenticado, **consulto e edito** meu nome e telefone em `/clientes/me`.
7. **US-7** — Como plataforma, **rejeito** dados inválidos e duplicados com erros claros (Problem Details) sem vazar informação sensível.

## Decisões e escopo

- Base `/api/v1`, JSON `camelCase`, pacote `br.com.juliherms`, módulos `cliente`, `restaurante`, `entrega` e `auth` (ver CLAUDE.md seção 4).
- Email e CPF únicos; CNPJ único. CPF e CNPJ validados pelos dígitos verificadores.
- Senha: mínimo de 8 caracteres, somente hash bcrypt.
- JWT RS256, expira em 1h; claims `sub` (`codigo` UUID do usuário), `groups` (perfil), `email`.
- Entregador e restaurante nascem `PENDENTE_APROVACAO`; entregador com `disponivel = false`, restaurante com `aberto = false`.
- Cada dono de restaurante tem um único restaurante. O cadastro do cliente exige um endereço inicial.
- Login com credencial errada ou usuário inativo retorna `401` com a mesma mensagem.
- Admin inicial vem de `ADMIN_EMAIL` e `ADMIN_SENHA_INICIAL`, só se ainda não houver nenhum `ADMIN`.
- Migration Flyway: `usuario`, `cliente`, `endereco`, `entregador`, `restaurante`. Colunas `snake_case`, PK `BIGINT` identity, coluna `codigo` UUID exposta na API.
- Nunca logar senha, token, hash nem CPF completo (mascarar `***.456.789-**`).

**Fora do escopo:** cardápio, pedidos, pagamentos, entregas; endpoints de aprovação do Admin (fatias 2 e 5); recuperação de senha, refresh token, logout, verificação de email; edição de email, CPF ou senha; endereços adicionais do cliente.

## Exemplos de aceitação

| # | Ação | Resultado |
|---|---|---|
| A1 | `POST /clientes` com dados válidos | `201`, header `Location`, corpo sem senha nem hash |
| A2 | `POST /clientes` com email já cadastrado | `409` Problem Details |
| A3 | `POST /clientes` com CPF de dígito verificador errado | `400`, `errors[]` aponta `cpf` |
| A4 | `POST /clientes` com senha de 7 caracteres | `400`, `errors[]` aponta `senha` |
| A5 | `POST /entregadores` válido | `201`, status `PENDENTE_APROVACAO`, `disponivel = false` |
| A6 | `POST /restaurantes` válido | `201`, status `PENDENTE_APROVACAO`, `aberto = false` |
| A7 | `POST /restaurantes` com CNPJ já cadastrado | `409` |
| A8 | `POST /auth/login` correto | `200` com `{ "token", "expiresIn" }` (`expiresIn` em segundos, 3600); o JWT contém `sub`, `groups`, `email` e expira em 1h |
| A9 | `POST /auth/login` com senha errada | `401` |
| A10 | `POST /auth/login` de usuário inativo | `401`, corpo idêntico ao de A9 |
| A11 | `POST /auth/login` de entregador `PENDENTE_APROVACAO` | `200` (pode logar, mas ainda não opera) |
| A12 | `GET /clientes/me` sem token | `401` |
| A13 | `GET /clientes/me` com token de `ENTREGADOR` | `403` |
| A14 | Inicialização sem nenhum `ADMIN` e com as variáveis definidas | `ADMIN` criado; login dele funciona |
| A15 | Inicialização com `ADMIN` já existente | nenhum admin novo; senha não é sobrescrita |

**Caso em que implementações plausíveis divergem — A16:** cadastrar um **entregador** com o email de um **cliente** já existente.
- Implementação A: `409`, um email só pode ter um perfil.
- Implementação B: aceita e cria um segundo `Usuario`, por validar unicidade só dentro do perfil.
Esta spec adota a A (decisão 1).

**A17:** `POST /clientes` com email já existente em **outro caso de maiúsculas** (`Ana@x.com` e `ana@x.com`) → `409`. O email é normalizado para minúsculas antes de gravar e comparar.

## Verificação

| Comportamento | Interface pública | O que o check pega | O que deixa passar |
|---|---|---|---|
| Validação de CPF, CNPJ, senha | teste unitário do validador, sem Quarkus | dígitos verificadores errados, CPF com dígitos repetidos (`111.111.111-11`) | integração com Bean Validation nos DTOs |
| Cadastros A1 a A7, A16, A17 | `@QuarkusTest` + RestAssured, PostgreSQL do Dev Services | status, corpo, unicidade, rollback quando falha metade do cadastro (usuário criado sem cliente) | concorrência: dois cadastros simultâneos com o mesmo email (cobertos só pela constraint `UNIQUE`; testar o `409` sob corrida) |
| Login A8 a A11 | `@QuarkusTest`, decodificando o JWT | claims, expiração, mensagem idêntica para senha errada e usuário inativo | tempo de resposta diferente entre os dois casos (enumeração por timing) |
| Autorização A12, A13 | `@QuarkusTest` com e sem token | `@RolesAllowed` ausente | posse de recurso: só há `/clientes/me`, então não há ID alheio para testar |
| Admin inicial A14, A15 | `@QuarkusTest` com perfil de teste e variáveis de ambiente | criação e idempotência | bootstrap em produção com configuração real |

**Checks humanos ou de runtime restantes:** conferir que nenhum log contém senha, token ou CPF completo (inspeção dos logs de um teste manual); gerar o par de chaves RSA em dev e confirmar que ficou fora do git.

## Decisões resolvidas

1. **Email e perfil:** um email só pode ter um perfil (A16 retorna `409`).
2. **Restaurantes por dono:** um usuário `RESTAURANTE` tem um único restaurante.
3. **Endereço no cadastro do cliente:** obrigatório, um endereço inicial.
4. **Resposta do login:** `{ "token": "...", "expiresIn": 3600 }`.
5. **Entregador pendente:** pode fazer login (A11); a trava de operação é aplicada nas fatias 3 e 5.

Padrões assumidos: o endereço do restaurante e o do cliente usam a mesma entidade `Endereco`; email normalizado para minúsculas.

## Decisões em aberto

Nenhuma bloqueante nesta fatia.
