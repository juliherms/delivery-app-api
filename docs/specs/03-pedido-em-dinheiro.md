# Fatia 3 — Pedido com pagamento em dinheiro

**Status: PRONTO PARA IMPLEMENTAÇÃO.** As decisões bloqueantes foram resolvidas no alinhamento. Os padrões assumidos estão na seção final.

Depende das fatias 1 (login, cliente) e 2 (restaurante e cardápio).

## Problema e resultado

O cliente já consegue ver o cardápio, mas não consegue pedir. Ao fim desta fatia: o cliente faz um pedido em **dinheiro** e acompanha o status; o restaurante aceita, prepara e marca como pronto para retirada, ou recusa; cliente, restaurante e Admin podem cancelar nos momentos permitidos, sempre com motivo; e toda mudança de status fica no histórico.

O pedido para em `PRONTO_PARA_RETIRADA`. As ações do entregador, o `PAGO` do pagamento em dinheiro, PIX, cartão e SSE ficam para as fatias seguintes.

## User stories

1. **US-1** — Como cliente, faço um pedido em dinheiro com itens de um restaurante, informando troco e, opcionalmente, outro endereço de entrega.
2. **US-2** — Como cliente, listo os meus pedidos e vejo o detalhe de cada um.
3. **US-3** — Como cliente, acompanho o status atual e o histórico do meu pedido.
4. **US-4** — Como cliente, cancelo o pedido enquanto o restaurante não o aceitou, informando o motivo.
5. **US-5** — Como restaurante, listo os pedidos recebidos (filtrando por status) e vejo o detalhe.
6. **US-6** — Como restaurante, aceito o pedido e marco como pronto para retirada.
7. **US-7** — Como restaurante, recuso ou cancelo um pedido confirmado ou em preparo, informando o motivo.
8. **US-8** — Como Admin, listo pedidos por status e cancelo um pedido com motivo.
9. **US-9** — Como plataforma, gravo cada mudança de status no histórico e impeço transições inválidas e concorrentes.

## Decisões e escopo

**Criação** (`POST /pedidos`, só `CLIENTE`)
- Corpo: `restauranteCodigo`, `formaPagamento`, `itens[]` (`produtoCodigo`, `quantidade`, `observacao`), `enderecoEntrega` opcional, `trocoPara` opcional.
- `formaPagamento` é obrigatório. Só `DINHEIRO` é aceito nesta fatia; `PIX` e `CARTAO_CREDITO` retornam `422` ("forma de pagamento ainda não disponível") até a fatia 4.
- Itens: de 1 a 30 itens diferentes; `quantidade` de 1 a 20; `observacao` até 200 caracteres. O mesmo produto em duas linhas retorna `400`.
- O preço vem sempre do cadastro do produto, nunca do corpo. `subtotal` de cada item = `precoUnitario × quantidade`; `total = soma(itens) + taxaEntrega`. `BigDecimal`, escala 2, `HALF_EVEN`.
- Snapshot: o pedido guarda cópia do nome do produto, do preço unitário, da taxa de entrega e do endereço de entrega. Mudanças posteriores no cardápio ou no cadastro não alteram o pedido.
- `enderecoEntrega` (mesmos campos do cadastro) é opcional; se omitido, usa o primeiro endereço do cliente.
- `trocoPara`: só para dinheiro, maior que zero e **maior ou igual ao total**; menor retorna `422`.
- O pedido nasce `CONFIRMADO`, com pagamento `DINHEIRO` em `PENDENTE`. Não há idempotência: enviar duas vezes cria dois pedidos.
- Ordem das validações: corpo (`400`) → recursos que não existem (`404`) → regras de negócio (`422`). A criação é atômica: se um item falha, nada é gravado.

**Transições** (a máquina de estados fica no domínio, em `pedido.avancarPara(novoStatus, ator, motivo)`)

| Transição | Quem | Observação |
|---|---|---|
| `CONFIRMADO → EM_PREPARO` | restaurante (dono) | aceite |
| `EM_PREPARO → PRONTO_PARA_RETIRADA` | restaurante (dono) | |
| `CONFIRMADO → CANCELADO` | cliente (dono do pedido) | motivo obrigatório |
| `CONFIRMADO` ou `EM_PREPARO → CANCELADO` | restaurante (dono) | `recusar`, motivo obrigatório |
| qualquer status exceto `ENTREGUE` e `CANCELADO` → `CANCELADO` | Admin | motivo obrigatório |

- Qualquer transição fora da tabela retorna `409`. `ENTREGADOR_ATRIBUIDO`, `SAIU_PARA_ENTREGA`, `ENTREGUE` e `AGUARDANDO_PAGAMENTO` existem no enum e no `CHECK` do banco (para a migration não precisar mudar), mas nenhuma operação desta fatia leva a eles.
- Ao cancelar, o pagamento em dinheiro `PENDENTE` vira `CANCELADO`.
- O restaurante pode aceitar e preparar mesmo que tenha sido bloqueado ou fechado depois de receber o pedido: bloquear só impede pedidos **novos**.
- `@Version` em `Pedido` e `Pagamento`: duas transições concorrentes no mesmo pedido terminam em uma vitória e um `409`.
- Toda transição, inclusive a criação, grava `HistoricoStatusPedido`: status anterior (nulo na criação), novo status, perfil de quem alterou, instante e motivo quando houver.

**Visibilidade**
- Cliente só vê os próprios pedidos; restaurante só os dele. Pedido de outro retorna `404`.
- O restaurante vê do cliente apenas nome e telefone, mais o endereço de entrega (nunca CPF nem email).
- O cliente vê o motivo de recusa e de cancelamento no histórico.

**Identificação e contrato:** recursos por `codigo` UUID; listagens `{ content, page, size, totalElements }`, padrão 20, máximo 100 (`400` acima); do mais novo para o mais antigo; erros em Problem Details; corpos de Resource `@NotNull @Valid`; códigos `201` + `Location` na criação.

**Adições em relação ao contrato do CLAUDE.md:** `GET /restaurantes/me/pedidos/{codigo}` (o restaurante precisa do detalhe) e `POST /admin/pedidos/{codigo}/cancelar`.

**Fora do escopo:** ações do entregador, `ENTREGADOR_ATRIBUIDO` em diante, `PAGO`; PIX e cartão; SSE; edição de pedido; endereços adicionais do cliente (`POST /clientes/me/enderecos`); idempotência; notificações.

## Endpoints

| Método e caminho | Perfil | Observação |
|---|---|---|
| `POST /pedidos` | CLIENTE | cria pedido e pagamento |
| `GET /pedidos?status=&page=&size=` | CLIENTE | só os meus |
| `GET /pedidos/{codigo}` | CLIENTE | detalhe |
| `GET /pedidos/{codigo}/status` | CLIENTE | status atual e histórico |
| `POST /pedidos/{codigo}/cancelar` | CLIENTE | `{ "motivo": "..." }` |
| `GET /restaurantes/me/pedidos?status=&page=&size=` | RESTAURANTE | |
| `GET /restaurantes/me/pedidos/{codigo}` | RESTAURANTE | detalhe com nome e telefone do cliente |
| `POST /restaurantes/me/pedidos/{codigo}/aceitar` | RESTAURANTE | sem corpo |
| `POST /restaurantes/me/pedidos/{codigo}/pronto` | RESTAURANTE | sem corpo |
| `POST /restaurantes/me/pedidos/{codigo}/recusar` | RESTAURANTE | `{ "motivo": "..." }` |
| `GET /admin/pedidos?status=&page=&size=` | ADMIN | |
| `POST /admin/pedidos/{codigo}/cancelar` | ADMIN | `{ "motivo": "..." }` |

`motivo`: `@NotBlank`, até 300 caracteres. As ações sem corpo (`aceitar`, `pronto`) não exigem `@NotNull` de corpo.

## Dados

- Migration `V3__pedido.sql`: `pedido`, `item_pedido`, `pagamento`, `historico_status_pedido`.
- `pedido`: `id`, `codigo` UUID, `version`, `cliente_id`, `restaurante_id`, `entregador_id` (nulo), `endereco_entrega_id` (cópia em uma nova linha de `endereco`), `forma_pagamento`, `status`, `subtotal`, `taxa_entrega`, `total`, `criado_em`; `CHECK` de `status` com todos os valores; índices em `status`, `cliente_id`, `restaurante_id`.
- `item_pedido`: `pedido_id`, `produto_id` **anulável com `ON DELETE SET NULL`**, `nome_produto`, `preco_unitario`, `quantidade`, `observacao`, `subtotal`.
- `pagamento`: `pedido_id` único, `forma`, `status`, `valor`, `troco_para` (nulo), `version`. Status de dinheiro: `PENDENTE`, `PAGO`, `CANCELADO` (`PAGO` só é usado na fatia 5).
- `historico_status_pedido`: `pedido_id`, `status_anterior` (nulo), `status_novo`, `alterado_por_perfil`, `alterado_por_usuario_id` (nulo), `motivo` (nulo), `alterado_em`.
- Dinheiro sempre `NUMERIC(10,2)`; sem `double`/`float`.

**Arquitetura:** módulos `pedido` e `pagamento`. O módulo `pedido` não acessa repositories de outros módulos; busca restaurante e produto por métodos de service (`RestauranteService`, `CardapioService`) e cria o pagamento por um service do módulo `pagamento`.

## Exemplos de aceitação

| # | Ação | Resultado |
|---|---|---|
| C1 | Cliente cria pedido válido (restaurante ativo e aberto, 2 itens) | `201`, `Location`, status `CONFIRMADO`, `total = itens + taxa`, pagamento `DINHEIRO`/`PENDENTE` |
| C2 | Mesmo pedido, `enderecoEntrega` omitido | usa o endereço do cadastro; o pedido guarda cópia |
| C3 | Mesmo pedido, `enderecoEntrega` informado | o pedido usa o informado, o cadastro não muda |
| C4 | Pedido com `precoUnitario` no corpo | o valor é ignorado; vale o preço do cadastro |
| C5 | Restaurante fechado | `422` |
| C6 | Restaurante pendente, bloqueado ou código inexistente | `404` |
| C7 | Produto indisponível | `422`, nada gravado |
| C8 | Produto de outro restaurante | `422`, nada gravado |
| C9 | Produto inexistente | `404` |
| C10 | O mesmo produto em duas linhas | `400`, `errors[]` aponta `itens` |
| C11 | `quantidade` 0, 21; lista vazia; 31 itens; `observacao` com 201 caracteres | `400` |
| C12 | `formaPagamento = PIX` | `422` |
| C13 | `trocoPara` menor que o total | `422`; igual ao total → `201` |
| C14 | Sem token → `401`; token de RESTAURANTE em `POST /pedidos` → `403` | |
| C15 | Restaurante aceita pedido `CONFIRMADO` | `200`, `EM_PREPARO`; histórico tem a transição |
| C16 | Restaurante marca `pronto` em `EM_PREPARO` | `200`, `PRONTO_PARA_RETIRADA` |
| C17 | `pronto` em pedido `CONFIRMADO`; `aceitar` duas vezes | `409` |
| C18 | Cliente cancela pedido `CONFIRMADO` com motivo | `200`, `CANCELADO`, pagamento `CANCELADO` |
| C19 | Cancelar sem motivo ou com motivo em branco | `400`, `errors[]` aponta `motivo` |
| C20 | Cliente cancela pedido `EM_PREPARO` | `409` |
| C21 | Restaurante recusa pedido `CONFIRMADO` e pedido `EM_PREPARO` | `200`, `CANCELADO` nos dois |
| C22 | Restaurante recusa pedido `PRONTO_PARA_RETIRADA` | `409` |
| C23 | Admin cancela pedido `PRONTO_PARA_RETIRADA` | `200`, `CANCELADO` |
| C24 | Admin cancela pedido já `CANCELADO` | `409` |
| C25 | Cliente A consulta ou cancela pedido do cliente B | `404` |
| C26 | Restaurante A aceita ou consulta pedido do restaurante B | `404` |
| C27 | `GET /pedidos/{codigo}/status` | status atual e histórico em ordem cronológica, com perfil, instante e motivo, sem ids nem emails |
| C28 | `GET /restaurantes/me/pedidos/{codigo}` | traz nome e telefone do cliente, sem CPF nem email |
| C29 | `GET /pedidos?status=CANCELADO&size=500` | `400` (`size`); com `size=20` → só cancelados do cliente |
| C30 | Pedido sem token, `GET /admin/pedidos` com token de CLIENTE | `401` / `403` |

**Casos em que implementações plausíveis divergem**
- **C31:** o dono muda o preço do produto de 42,00 para 50,00 **depois** do pedido. Resultado esperado: o pedido continua com preço 42,00 e o mesmo total. Uma implementação que lê o preço pelo produto mudaria o total.
- **C32:** o dono apaga o produto depois do pedido. Resultado esperado: o pedido continua com nome e preço do item (a chave do produto vira nula). Uma implementação com chave obrigatória falharia ao apagar, ou apagaria o item.
- **C33:** o restaurante é **bloqueado ou fechado** depois do pedido `CONFIRMADO`. Resultado esperado: ele ainda aceita e prepara. Uma implementação poderia cancelar ou travar o pedido.
- **C34:** aceite e cancelamento do cliente chegam ao mesmo tempo. Resultado esperado: exatamente um vence (`200`) e o outro recebe `409`; o histórico tem uma única transição a partir de `CONFIRMADO`.
- **C35:** pedido com um item inválido no meio da lista (o terceiro de cinco é indisponível). Resultado esperado: `422` e nenhum pedido nem item gravado.

## Verificação

| Comportamento | Interface pública | O que o check pega | O que deixa passar |
|---|---|---|---|
| Matriz de transições e atores (todas as combinações status × ator) | teste unitário puro de `pedido.avancarPara`, sem Quarkus | transição permitida a quem não devia, motivo ausente, status final | integração com a API e o banco |
| Cálculo de total e snapshot | teste unitário do domínio e API (C1 a C4, C31, C32) | arredondamento, preço vindo do corpo, mudança de preço depois | preço lido por consulta desatualizada entre transações |
| Criação C1 a C14, C35 | `@QuarkusTest` + RestAssured, PostgreSQL 16 | status, validações, atomicidade, isolamento por perfil | carga e muitos itens grandes |
| Transições C15 a C26 | `@QuarkusTest` com tokens de cliente, restaurante e Admin | `409`, `404`, motivo, pagamento cancelado | autorização em endpoints de outras fatias |
| Histórico C27, C28 | `@QuarkusTest` lendo a API | ordem e conteúdo, ausência de PII | consultas diretas ao banco |
| Concorrência C34 | `@QuarkusTest` com duas threads sobre o mesmo pedido | `@Version` funcionando, um único vencedor | contenção em produção com vários nós |
| Chave anulável C32, migration `V3` | `@QuarkusTest` apagando o produto; subir o app contra `postgres:16` | `ON DELETE SET NULL`, schema validado pelo Hibernate | migração sobre dados reais já existentes |

**Checks humanos ou de runtime restantes:** rodar o app em modo dev e exercitar a jornada completa (cliente pede, restaurante aceita e marca pronto, cliente consulta o histórico; cancelamentos); conferir que os logs de pedido trazem o `codigo` do pedido e nenhum dado pessoal, endereço nem telefone do cliente.

## Padrões assumidos (não bloqueiam)

- Restaurante `PENDENTE` ou `BLOQUEADO` na criação do pedido é tratado como inexistente (`404`), igual ao cardápio público; só `ATIVO` e fechado retorna `422`.
- Nesta fatia só existe `Ator` cliente, restaurante, Admin e sistema; o ator entregador entra na fatia 5.
- O histórico guarda o perfil de quem alterou e o id do usuário internamente, mas a API só devolve o perfil.
- A listagem do restaurante mostra todos os status, inclusive `CANCELADO`.
- `motivo` aceita até 300 caracteres e não é editável depois.

## Decisões em aberto

Nenhuma bloqueante nesta fatia. Duas ficam registradas para as fatias seguintes: a **expiração da reserva** do entregador (fatia 5) e o **cancelamento do pedido por falta de atendimento** do restaurante (por exemplo, `CONFIRMADO` há mais de 30 minutos sem aceite), que não foi pedido e fica fora do escopo.
