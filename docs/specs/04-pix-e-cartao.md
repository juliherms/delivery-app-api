# Fatia 4 — Pagamento por PIX e cartão de crédito (simulados)

**Status: PRONTO PARA IMPLEMENTAÇÃO.** As decisões bloqueantes foram resolvidas no alinhamento. Os padrões assumidos estão na seção final.

Depende das fatias 1 a 3 (login, cardápio, pedido em dinheiro e máquina de estados).

## Problema e resultado

Hoje o cliente só paga em dinheiro na entrega. Ao fim desta fatia ele também paga por **PIX** (código copia-e-cola, confirmado de forma assíncrona) e por **cartão de crédito** (aprovação imediata), tudo **simulado**, atrás de uma interface que permite trocar por um gateway real no futuro. Pagamento recusado ou expirado cancela o pedido; cancelar um pedido já pago estorna o valor.

Fora desta fatia: as ações do entregador e o `PAGO` do dinheiro (fatia 5).

## User stories

1. **US-1** — Como cliente, faço um pedido pagando por **PIX** e recebo o código copia-e-cola.
2. **US-2** — Como cliente, vejo meu pedido PIX virar `CONFIRMADO` quando o pagamento é aprovado, sem fazer nada.
3. **US-3** — Como cliente, tenho o pedido PIX cancelado se não pagar em 15 minutos.
4. **US-4** — Como cliente, faço um pedido pagando com **cartão de crédito** e o pedido já nasce confirmado.
5. **US-5** — Como cliente, vejo o pedido cancelado quando o cartão é recusado, com o motivo.
6. **US-6** — Como cliente, restaurante ou Admin, ao cancelar um pedido com pagamento aprovado, o valor é estornado.
7. **US-7** — Como restaurante, só vejo e atendo pedidos PIX depois de pagos (`CONFIRMADO`).
8. **US-8** — Como desenvolvedor, confirmo um PIX na hora por um endpoint de simulação, apenas em `dev` e `test`.
9. **US-9** — Como plataforma, troco o processador de pagamento sem mexer no pedido: tudo fica atrás de `ProcessadorPagamento`.

## Decisões e escopo

**Criação** (`POST /pedidos`, só `CLIENTE`) — acrescenta ao corpo da fatia 3:
- `formaPagamento`: `DINHEIRO`, `PIX` ou `CARTAO_CREDITO` (o `422` de "forma ainda não disponível" da fatia 3 deixa de existir).
- `cartao` (objeto, **obrigatório** com `CARTAO_CREDITO` e **proibido** nas outras formas: `400`): `numero` (13 a 19 dígitos, só dígitos), `validade` (`MM/AAAA`, não vencida; o mês corrente ainda vale), `cvv` (3 ou 4 dígitos), `titular` (não vazio, até 120 caracteres). **Sem validação de Luhn.**
- `trocoPara` com PIX ou cartão retorna `422`.
- A ordem das validações continua: corpo (`400`) → recursos inexistentes (`404`) → regras de negócio (`422`).

**PIX**
- O pedido nasce `AGUARDANDO_PAGAMENTO`, com pagamento `PENDENTE`, `codigoPix` (texto fictício, copia-e-cola), `expiraEm` (criação + 15 min) e `codigo` do pagamento na resposta.
- Um job do `quarkus-scheduler` aprova o PIX **cerca de 10 s** depois da criação: pagamento `APROVADO`, e o pedido vai a `CONFIRMADO` (ator `SISTEMA`) por **CDI Event** de pagamento aprovado.
- Passados 15 minutos sem aprovação: pagamento `EXPIRADO` e pedido `CANCELADO` (ator `SISTEMA`, motivo "pagamento expirado").
- Os tempos (atraso da aprovação automática, validade, intervalo do job) são **propriedades**. No perfil `test` o scheduler fica desligado (`quarkus.scheduler.enabled=false`) e os testes chamam `PagamentoService.processarPix(codigo, instante)` com o relógio que quiserem, sem depender de espera.

**Cartão**
- Aprovação síncrona dentro da criação. Cartão cujo número termina em `0000` é **recusado**; qualquer outro é aprovado.
- Aprovado: a resposta já traz o pedido `CONFIRMADO` e o pagamento `APROVADO`, com `transacaoId` fictício. O histórico registra `null → AGUARDANDO_PAGAMENTO` (cliente) e `AGUARDANDO_PAGAMENTO → CONFIRMADO` (Sistema), como no PIX, porque o pagamento só existe depois que o pedido é gravado.
- Recusado: `201`, pedido já `CANCELADO` (ator `SISTEMA`, motivo "pagamento recusado"), pagamento `RECUSADO`. O histórico registra a criação como `null → AGUARDANDO_PAGAMENTO` e, em seguida, `AGUARDANDO_PAGAMENTO → CANCELADO`, para ser coerente com a máquina de estados.
- **Dados sensíveis:** só `ultimos4Digitos` e `bandeira` (derivada do prefixo: `VISA` começa com 4; `MASTERCARD` com 51 a 55 ou 2221 a 2720; `ELO` por prefixos conhecidos; senão `OUTRA`) são gravados e devolvidos. O número completo e o CVV **nunca** são persistidos, logados nem devolvidos; `toString()` de requests os mascara.

**Transições novas e ajustadas** (continuam em `pedido.avancarPara`)

| Transição | Quem | Observação |
|---|---|---|
| `AGUARDANDO_PAGAMENTO → CONFIRMADO` | Sistema | pagamento aprovado |
| `AGUARDANDO_PAGAMENTO → CANCELADO` | Sistema | pagamento recusado ou expirado (motivo automático) |
| `AGUARDANDO_PAGAMENTO → CANCELADO` | Cliente | motivo obrigatório (já permitido na fatia 3) |
| `CONFIRMADO` ou `EM_PREPARO → CANCELADO` | Restaurante, Admin | como na fatia 3 |

O restaurante **não** age sobre `AGUARDANDO_PAGAMENTO` (`409` nas ações, mas na prática `404`, ver visibilidade).

**Efeito no pagamento ao cancelar**

| Pagamento antes | Depois |
|---|---|
| dinheiro `PENDENTE` | `CANCELADO` (já existia) |
| PIX `PENDENTE` (cliente cancela antes de pagar) | `CANCELADO` |
| `APROVADO` (PIX ou cartão) | `ESTORNADO`, imediato |
| `RECUSADO`, `EXPIRADO` | permanece |

**Visibilidade**
- `GET /restaurantes/me/pedidos` não lista pedidos `AGUARDANDO_PAGAMENTO`; `GET /restaurantes/me/pedidos/{codigo}` e as ações retornam `404` para eles. Passam a aparecer quando viram `CONFIRMADO`. Com o filtro `?status=AGUARDANDO_PAGAMENTO` a lista vem vazia.
- O cliente vê tudo do próprio pedido, incluindo `codigoPix` e `expiraEm`. O Admin lista todos, inclusive `AGUARDANDO_PAGAMENTO`.

**Concorrência:** aprovação do job, expiração, cancelamento do cliente e do Admin disputam o mesmo pedido; `@Version` de `Pedido` e `Pagamento` garante um vencedor. O job ignora o conflito (log, sem erro) e reavalia no ciclo seguinte. Um PIX já `CANCELADO` ou `EXPIRADO` nunca é aprovado depois.

**Endpoint de simulação:** `POST /pagamentos/{codigo}/simular-confirmacao`, existe **somente** nos perfis `dev` e `test` (nos demais retorna `404`, como se a rota não existisse). Exige token válido de `CLIENTE` dono do pedido ou de `ADMIN`; aprova o PIX `PENDENTE` na hora, com o mesmo efeito do job (`200` com o pedido). Pagamento que não é PIX ou não está `PENDENTE`: `409`. Código inexistente ou de outro cliente: `404`.

**Arquitetura:** `ProcessadorPagamento { boolean suporta(FormaPagamento); ResultadoPagamento processar(Pagamento); }` no módulo `pagamento` (`application`), com `ProcessadorPix` e `ProcessadorCartao`; dinheiro não passa por processador. O módulo `pedido` pede o pagamento ao service de `pagamento` e **reage** à aprovação por CDI Event (`PagamentoAprovado`); o módulo `pagamento` não conhece o `Pedido`. Dependência nova: `quarkus-scheduler` (já prevista na stack).

**Dados:** migration `V4__pagamento_pix_cartao.sql`: em `pagamento`, `codigo` UUID único (preenchido também para linhas existentes), `codigo_pix`, `expira_em`, `ultimos4_digitos` (a estratégia de nomes do Hibernate não separa o dígito), `bandeira`, `transacao_id`, `criado_em`, todos anuláveis; índice em `(forma, status)` para o job. `NUMERIC(10,2)` para dinheiro.

**Fora do escopo:** gateway real, 3DS, parcelamento, reenvio de PIX depois de expirado, estorno parcial, SSE, notificações.

## Endpoints

| Método e caminho | Perfil | Observação |
|---|---|---|
| `POST /pedidos` | CLIENTE | agora com `PIX` e `CARTAO_CREDITO` |
| `GET /pedidos/{codigo}` | CLIENTE | `pagamento` traz `codigo`, `forma`, `status`, `valor`, `codigoPix`/`expiraEm` (PIX) ou `ultimos4Digitos`/`bandeira` (cartão) |
| `POST /pagamentos/{codigo}/simular-confirmacao` | CLIENTE (dono) ou ADMIN | só `dev`/`test` |
| `GET /restaurantes/me/pedidos[...]` | RESTAURANTE | passa a esconder `AGUARDANDO_PAGAMENTO` |

## Exemplos de aceitação

| # | Ação | Resultado |
|---|---|---|
| P1 | Pedido PIX válido | `201`, `Location`, status `AGUARDANDO_PAGAMENTO`, pagamento `PIX`/`PENDENTE` com `codigoPix` e `expiraEm` ≈ criação + 15 min |
| P2 | Passam ~10 s (job ligado) ou chama `simular-confirmacao` | pagamento `APROVADO`, pedido `CONFIRMADO`, histórico com `AGUARDANDO_PAGAMENTO → CONFIRMADO` por `SISTEMA` |
| P3 | PIX não pago até `expiraEm` | pagamento `EXPIRADO`, pedido `CANCELADO` por `SISTEMA`, motivo "pagamento expirado" |
| P4 | Cliente cancela PIX `AGUARDANDO_PAGAMENTO` com motivo | `200`, pedido `CANCELADO`, pagamento `CANCELADO` |
| P5 | Depois de P4 ou P3, `simular-confirmacao` | `409`; pedido continua `CANCELADO` |
| P6 | Pedido com cartão aprovado (final ≠ 0000) | `201`, status `CONFIRMADO`, pagamento `CARTAO_CREDITO`/`APROVADO`, `ultimos4Digitos`, `bandeira`, sem número nem CVV na resposta |
| P7 | Cartão terminado em `0000` | `201`, status `CANCELADO`, pagamento `RECUSADO`, histórico `null → AGUARDANDO_PAGAMENTO → CANCELADO` por `SISTEMA`, motivo "pagamento recusado" |
| P8 | Cliente cancela pedido de cartão `CONFIRMADO` | `200`, `CANCELADO`, pagamento `ESTORNADO` |
| P9 | Restaurante recusa pedido PIX já aprovado em `EM_PREPARO` | `200`, `CANCELADO`, pagamento `ESTORNADO` |
| P10 | Admin cancela pedido de cartão `PRONTO_PARA_RETIRADA` | `200`, `CANCELADO`, pagamento `ESTORNADO` |
| P11 | Restaurante lista/consulta/aceita pedido PIX `AGUARDANDO_PAGAMENTO` | ausente da lista; detalhe e ações `404`; após aprovação, aparece e aceita normalmente |
| P12 | `formaPagamento = CARTAO_CREDITO` sem `cartao`; `cartao` com `DINHEIRO`/`PIX` | `400`, `errors[]` aponta `cartao` |
| P13 | Cartão com número de 12 ou 20 dígitos, letras, validade vencida ou mal formatada, CVV de 2 ou 5 dígitos, titular em branco | `400`, `errors[]` aponta o campo (`cartao.numero`, `cartao.validade`...) |
| P14 | `trocoPara` com PIX ou cartão | `422` |
| P15 | Cartão com validade no mês corrente | aceito |
| P16 | `simular-confirmacao` em pedido de dinheiro ou cartão | `409` |
| P17 | `simular-confirmacao` com token de outro cliente | `404`; sem token `401`; com restaurante `403` |

**Casos em que implementações plausíveis divergem**
- **P18:** o cartão é recusado. Esperado: `201` com pedido `CANCELADO`, e **não** `422` com nada gravado. Uma implementação que lança erro antes de gravar perde o registro.
- **P19:** o job aprova o PIX no mesmo instante em que o cliente cancela. Esperado: exatamente um vence; se o cancelamento vencer, o pagamento é `CANCELADO` e **nunca** vira `APROVADO`; se a aprovação vencer, o cancelamento recebe `409` por conflito de versão; o pedido fica `CONFIRMADO` e o cliente pode tentar cancelar de novo (o que estorna o valor).
- **P20:** o PIX expira enquanto o cliente chama `simular-confirmacao`. Esperado: um vence; o outro recebe `409` e nunca existe pedido `CONFIRMADO` com pagamento `EXPIRADO`.
- **P21:** o número do cartão aparece em algum lugar? Esperado: não aparece em resposta, log nem banco; só `ultimos4Digitos` e `bandeira`. Uma implementação que persiste o número "só na simulação" falha.
- **P22:** o job roda duas vezes sobre o mesmo PIX. Esperado: uma única aprovação e uma única transição no histórico.

## Verificação

| Comportamento | Interface pública | O que o check pega | O que deixa passar |
|---|---|---|---|
| Transições novas e atores (`SISTEMA`, `AGUARDANDO_PAGAMENTO`) | teste unitário puro de `pedido.avancarPara` (matriz ampliada) | transição permitida a quem não devia, motivo ausente | integração com banco |
| Regras de pagamento (final 0000, bandeira, validade, estorno) | testes unitários de `ProcessadorCartao`, `ProcessadorPix` e `Pagamento` | recusa errada, bandeira errada, estorno indevido | persistência e API |
| Criação PIX e cartão P1, P6, P7, P12 a P15 | `@QuarkusTest` + RestAssured, PostgreSQL 16 | status, validações, ausência do número/CVV na resposta | comportamento do relógio real |
| Aprovação e expiração P2, P3, P22 | `@QuarkusTest` chamando o serviço do job direto (sem esperar) e `simular-confirmacao` | transição, histórico, idempotência | agendamento real do `quarkus-scheduler` |
| Cancelamentos e estorno P4, P8 a P10 | `@QuarkusTest` com tokens de cliente, restaurante e Admin | status do pagamento após cada ator | — |
| Visibilidade P11, simulação P5, P16, P17 | `@QuarkusTest` | `404`/`409`/`403`, lista sem `AGUARDANDO_PAGAMENTO` | — |
| Concorrência P19, P20 | `@QuarkusTest` determinístico (versão antiga numa transação) e duas threads | `@Version`, um vencedor, sem `CONFIRMADO` com `EXPIRADO` | contenção com vários nós |
| Dados sensíveis P21 | teste que cria cartão e varre resposta, banco (`pagamento`) e log capturado | número ou CVV vazando | logs de outras bibliotecas |
| `simular-confirmacao` ausente fora de `dev`/`test` | teste de configuração do perfil (rota desabilitada por propriedade) | rota exposta em produção | deploy real |
| Migration `V4` | subir contra `postgres:16` com Flyway e `validate` | schema divergente do mapeamento, `codigo` nulo em linhas antigas | volume real de dados |

**Checks humanos ou de runtime restantes:** rodar o app em `dev` com o job **ligado** e observar um PIX ser aprovado sozinho em cerca de 10 s e outro expirar com a validade reduzida por propriedade; conferir nos logs o `codigo` do pedido e a ausência de número/CVV do cartão, CPF, endereço e telefone.

## Padrões assumidos (não bloqueiam)

- `codigo` do pagamento (UUID) é o identificador exposto; o id numérico não vaza.
- Bandeira por prefixo: `VISA` (4), `MASTERCARD` (51 a 55, 2221 a 2720), `ELO` (prefixos 4011, 4312, 4389, 4514, 4576, 5041, 5066, 5090, 6277, 6362, 6363, 6504, 6516 e 650), senão `OUTRA`. A lista é aproximada e serve só para exibição.
- O job roda a cada poucos segundos (propriedade) e procura PIX `PENDENTE` com `criadoEm` além do atraso de aprovação, ou com `expiraEm` vencido.
- A mensagem de motivo automático é fixa em português: "pagamento recusado" e "pagamento expirado".
- Pagamento `PIX` e `CARTAO_CREDITO` nunca ficam `PAGO` (isso é só do dinheiro, na fatia 5).

## Decisões em aberto

Nenhuma bloqueante nesta fatia. Fica registrado para depois: o reenvio de PIX expirado (novo código) e o estorno parcial, ambos fora do escopo.
