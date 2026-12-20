# Fatia 2 — Restaurante e cardápio

**Status: PRONTO PARA IMPLEMENTAÇÃO.** As decisões bloqueantes foram resolvidas no alinhamento. Os padrões assumidos e as verificações pendentes estão na seção final.

Depende da fatia 1 (cadastro de restaurante, login e JWT).

## Problema e resultado

Hoje um restaurante se cadastra, mas ninguém o aprova, ele não tem cardápio e o cliente não consegue encontrá-lo. Ao fim desta fatia: o Admin aprova ou bloqueia restaurantes; o dono monta categorias e produtos e abre ou fecha o restaurante; e qualquer visitante lista restaurantes e vê o cardápio com preços.

## User stories

1. **US-1** — Como Admin, listo restaurantes por status para encontrar os pendentes.
2. **US-2** — Como Admin, aprovo, reprovo ou bloqueio um restaurante.
3. **US-3** — Como dono, consulto o meu restaurante, inclusive o status.
4. **US-4** — Como dono, crio, listo, altero e apago **categorias** do meu cardápio.
5. **US-5** — Como dono, crio, listo, altero e apago **produtos**, e marco um produto como indisponível.
6. **US-6** — Como dono, abro e fecho o restaurante.
7. **US-7** — Como visitante, listo restaurantes ativos, filtrando por nome e cidade, com paginação.
8. **US-8** — Como visitante, vejo o cardápio de um restaurante ativo, agrupado por categoria, com preços.

## Decisões e escopo

**Ciclo de vida**
- Dono `PENDENTE_APROVACAO` pode montar o cardápio, mas não pode abrir: `aberto = true` só é aceito com status `ATIVO`, senão `422`. Fechar é sempre permitido.
- O Admin faz `PENDENTE_APROVACAO → ATIVO | BLOQUEADO` e `ATIVO ↔ BLOQUEADO`. Nunca volta a `PENDENTE_APROVACAO`. Pedir o mesmo status que o restaurante já tem ou voltar a pendente retorna `409`.
- **Bloquear fecha o restaurante** (`aberto = false`). Reativar **não reabre**: o dono abre de novo. Bloquear não cancela pedidos em andamento; só impede os novos (a trava de pedido é aplicada na fatia 3).

**Visibilidade pública**
- `GET /restaurantes` lista restaurantes `ATIVO`, inclusive os fechados, com o campo `aberto`.
- O cardápio de um restaurante que não está `ATIVO` (ou que não existe) retorna `404`.
- O cardápio público traz só produtos `disponivel = true`. Categoria sem nenhum produto disponível é omitida.
- Categorias por `ordemExibicao` crescente, com `ordemExibicao` nula por último; empate por nome. Produtos de uma categoria ordenados por nome.

**Busca:** `nome` e `cidade` por "contém", sem diferenciar maiúsculas nem acentos (extensão `unaccent` do PostgreSQL), ordenada por nome. Paginação padrão 20; `size` acima de 100 retorna `400`.

**Categorias e produtos**
- `ordemExibicao`: inteiro ≥ 0, opcional; empates são aceitos.
- Produto: preço > 0 e ≤ 99999999.99 (`BigDecimal`, escala 2); descrição até 500 caracteres; nome único dentro da categoria, sem diferenciar maiúsculas (`409`); o mesmo nome em outra categoria é aceito.
- Produto é apagado de vez. Categoria só é apagada se estiver vazia (`422`).
- Só o dono altera o cardápio dele. O Admin **não** edita cardápio nesta fatia.

**Identificação e acesso**
- Recursos na URL usam o `codigo` UUID. O dono é identificado pelo `sub` do JWT; acessar categoria ou produto de **outro** restaurante retorna `404` (não revela que existe).
- Base `/api/v1`; erros em Problem Details; listagens `{ content, page, size, totalElements }`.

**Adições em relação ao contrato do CLAUDE.md** (necessárias para o fluxo funcionar): `GET /restaurantes/me` (o dono precisa ver o status) e `GET /admin/restaurantes?status=` (o Admin precisa descobrir os `codigo` dos pendentes).

**Fora do escopo:** edição de cardápio pelo Admin; imagens; estoque; horário de funcionamento; avaliações; `PATCH /admin/entregadores/{codigo}/status` (fatia 5); qualquer lógica de pedido.

## Endpoints

| Método e caminho | Perfil | Observação |
|---|---|---|
| `GET /admin/restaurantes?status=&page=&size=` | ADMIN | status opcional |
| `PATCH /admin/restaurantes/{codigo}/status` | ADMIN | corpo `{ "status": "ATIVO" }` |
| `GET /restaurantes/me` | RESTAURANTE | |
| `GET/POST /restaurantes/me/categorias` | RESTAURANTE | lista todas as categorias do dono |
| `PUT/DELETE /restaurantes/me/categorias/{codigo}` | RESTAURANTE | |
| `GET/POST /restaurantes/me/produtos` | RESTAURANTE | `GET` lista inclusive indisponíveis; filtro `categoria` |
| `PUT/DELETE /restaurantes/me/produtos/{codigo}` | RESTAURANTE | `PUT` pode mover para outra categoria do dono |
| `PATCH /restaurantes/me/abertura` | RESTAURANTE | corpo `{ "aberto": true }` |
| `GET /restaurantes?nome=&cidade=&page=&size=` | público | |
| `GET /restaurantes/{codigo}/cardapio` | público | |

## Dados

- Migration `V2__cardapio.sql`: `CREATE EXTENSION IF NOT EXISTS unaccent`, tabelas `categoria` e `produto`.
- `categoria`: `id`, `codigo` UUID, `restaurante_id` FK, `nome`, `ordem_exibicao` INT nulo, `CHECK (ordem_exibicao >= 0)`.
- `produto`: `id`, `codigo` UUID, `categoria_id` FK, `nome`, `descricao` VARCHAR(500), `preco` `NUMERIC(10,2)` com `CHECK (preco > 0)`, `disponivel` BOOLEAN padrão `TRUE`; índice único em `(categoria_id, lower(nome))`.
- Índices: `categoria.restaurante_id`, `produto.categoria_id`, `restaurante.status`.

## Exemplos de aceitação

| # | Ação | Resultado |
|---|---|---|
| B1 | Admin lista `?status=PENDENTE_APROVACAO` | `200`, só restaurantes pendentes, com `codigo` |
| B2 | Admin muda pendente para `ATIVO` | `200`, status `ATIVO` |
| B3 | Admin muda `ATIVO` para `ATIVO` | `409` |
| B4 | Admin tenta voltar `ATIVO` para `PENDENTE_APROVACAO` | `409` |
| B5 | Token de RESTAURANTE em `/admin/restaurantes` | `403` |
| B6 | Dono pendente cria categoria e produto | `201` nos dois |
| B7 | Dono pendente faz `PATCH abertura` com `aberto: true` | `422`; com `aberto: false` → `200` |
| B8 | Dono ativo abre o restaurante | `200`, `aberto = true` |
| B9 | Admin bloqueia restaurante aberto | status `BLOQUEADO`, `aberto = false` |
| B10 | `GET /restaurantes/me` do dono bloqueado | `200`, `status = BLOQUEADO`, `aberto = false` |
| B11 | Dono bloqueado tenta abrir | `422` |
| B12 | Categoria `ordemExibicao` repetida | `201`, empate resolvido por nome |
| B13 | Produto com preço `0` ou `100000000.00` | `400`, `errors[]` aponta `preco` |
| B14 | Produto com nome repetido na categoria (`Pizza` e `pizza`) | `409` |
| B15 | Mesmo nome de produto em outra categoria | `201` |
| B16 | Apagar categoria com produtos | `422` |
| B17 | Apagar categoria vazia / apagar produto | `204` |
| B18 | Dono A faz `PUT`/`DELETE` em categoria do restaurante B | `404` |
| B19 | Criar produto com `categoriaCodigo` de outro restaurante | `404` |
| B20 | `GET /restaurantes` sem filtro | só `ATIVO`, ordenado por nome, `page=0`, `size=20` |
| B21 | `GET /restaurantes?nome=PIZZA&cidade=sao paulo` | encontra "Pizzaria Boa" em "São Paulo" |
| B22 | `GET /restaurantes?size=500` | `400` |
| B23 | `GET /restaurantes/{codigo}/cardapio` de ativo | categorias ordenadas; só produtos disponíveis |
| B24 | Cardápio de pendente, bloqueado ou código inexistente | `404` |
| B25 | Sem token em `/restaurantes/me` | `401`; token de CLIENTE → `403` |

**Casos em que implementações plausíveis divergem**
- **B26:** restaurante `ATIVO` e aberto é bloqueado e depois reativado pelo Admin. Resultado esperado: fica `ATIVO` e **fechado**. Uma implementação poderia reabrir sozinha.
- **B27:** categoria cujos produtos estão todos indisponíveis. Resultado esperado: **omitida** do cardápio público, mas listada em `GET /restaurantes/me/categorias`. Uma implementação poderia mostrá-la vazia.
- **B28:** categorias `ordemExibicao = null`, `ordemExibicao = 0` e `ordemExibicao = 2`. Resultado esperado: `0`, `2`, depois `null`. Uma implementação com `ORDER BY` padrão do PostgreSQL poria o `null` por último só em ordem crescente, mas outra poderia tratá-lo como `0`.

## Verificação

| Comportamento | Interface pública | O que o check pega | O que deixa passar |
|---|---|---|---|
| Status do Admin B1 a B5, B9 a B11, B26 | `@QuarkusTest` + RestAssured, PostgreSQL 16 do Dev Services | transições, `aberto = false` ao bloquear, não reabrir ao reativar, 403/409 | restaurante bloqueado com pedido em andamento (a fatia 3 não existe ainda) |
| Cardápio do dono B6 a B19 | `@QuarkusTest` com token de dono | validações, `409`/`422`, isolamento entre donos | corrida de dois produtos com o mesmo nome (coberta só pelo índice único; testar o `409`) |
| Listagem e busca B20 a B22 | `@QuarkusTest` com dados semeados no teste | filtros, acento, caixa, limite de `size`, paginação | desempenho: `unaccent` não usa índice, então listas grandes ficam lentas |
| Cardápio público B23 a B28 | `@QuarkusTest` sem token | ordenação, omissão de categoria, 404 | consistência sob alteração simultânea do dono |
| Migration `unaccent` | subir o app contra `postgres:16` | a extensão existe e a validação de schema passa | permissões do banco de produção |
| Regras de domínio (transições de status, abertura) | teste unitário puro, sem Quarkus | todas as combinações de transição | integração com a API |

**Checks humanos ou de runtime restantes:** rodar o app em modo dev e exercitar o fluxo completo: cadastrar restaurante, aprovar como Admin, montar cardápio, abrir, listar e ver o cardápio. Confirmar também que o usuário de banco de produção pode executar `CREATE EXTENSION unaccent` (a extensão é "trusted" no PostgreSQL 13+, mas isso só se confirma no banco real).

## Padrões assumidos (não bloqueiam)

- Nome de categoria único por restaurante, sem diferenciar maiúsculas (`409`). Isso não foi discutido, e é o espelho da regra do produto.
- Dono `BLOQUEADO` pode continuar editando o cardápio (fica invisível), mas não pode abrir.
- `size` acima de 100 retorna `400`, e não é reduzido silenciosamente.
- Mudar produto de categoria é permitido só entre categorias do próprio dono.
- Resposta de listagem pública traz `codigo`, `nome`, `cidade`, `uf`, `taxaEntrega` e `aberto`.

## Decisões em aberto

Nenhuma bloqueante nesta fatia. Uma depende da **fatia 3**: o `ItemPedido` deve referenciar o produto com chave estrangeira anulável (`ON DELETE SET NULL`), já que o pedido guarda cópia de nome e preço, para que apagar um produto vendido não seja bloqueado nem quebre o histórico.
