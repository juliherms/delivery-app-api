# Fatia 5 — Entregador e entrega até `ENTREGUE`

**Status: PRONTO PARA IMPLEMENTAÇÃO.** As decisões bloqueantes foram resolvidas no alinhamento. Os padrões assumidos estão na seção final.

Depende das fatias 1 a 4 (cadastro de entregador, pedido, máquina de estados e pagamento).

## Problema e resultado

Hoje o pedido para em `PRONTO_PARA_RETIRADA`: ninguém o leva ao cliente. Ao fim desta fatia: o Admin aprova entregadores; o entregador aprovado liga a disponibilidade, vê os pedidos prontos, aceita (reserva), retira no restaurante e entrega; o pagamento em dinheiro vira `PAGO` na entrega; uma reserva abandonada volta sozinha para a lista; e cliente e restaurante sabem quem está entregando. Toda mudança fica no histórico.

Fora desta fatia: GPS, avaliações, repasse ao entregador, filtro por região, SSE e notificações.

## User stories

1. **US-1** — Como Admin, aprovo ou bloqueio um entregador.
2. **US-2** — Como entregador aprovado, ligo e desligo a minha disponibilidade.
3. **US-3** — Como entregador disponível, listo os pedidos prontos para retirada com o resumo necessário para escolher.
4. **US-4** — Como entregador, aceito (reservo) um pedido e passo a ver os dados completos para entregar.
5. **US-5** — Como entregador, retiro o pedido no restaurante e marco como entregue.
6. **US-6** — Como entregador, desisto de uma reserva antes de retirar.
7. **US-7** — Como plataforma, devolvo à lista a reserva que ninguém retirou em 15 minutos.
8. **US-8** — Como entregador, listo as minhas entregas (inclusive as canceladas depois do aceite).
9. **US-9** — Como cliente e como restaurante, vejo quem está entregando (nome e veículo).
10. **US-10** — Como plataforma, marco o pagamento em dinheiro como `PAGO` quando o pedido é entregue e impeço aceite duplo e transições inválidas.

## Decisões e escopo

**Aprovação** (`PATCH /admin/entregadores/{codigo}/status`, só `ADMIN`; corpo `{ "status": "ATIVO" | "BLOQUEADO" }`)
- Mesmas regras do restaurante: `PENDENTE_APROVACAO → ATIVO | BLOQUEADO` e `ATIVO ↔ BLOQUEADO`; nunca volta a `PENDENTE_APROVACAO` ou repetir o status atual (`409`, como no restaurante). Código inexistente: `404`. Resposta `200` com o entregador.
- **Bloquear** desliga a disponibilidade e impede aceites novos; **não** cancela entregas em andamento: o entregador bloqueado ainda pode retirar, entregar e desistir das que já reservou.

**Disponibilidade** (`PATCH /entregadores/me/disponibilidade`, só `ENTREGADOR`; corpo `{ "disponivel": true | false }`)
- Só entregador `ATIVO` altera (`PENDENTE_APROVACAO` ou `BLOQUEADO`: `422`). `200` com o entregador. Desligar não afeta entregas em andamento.

**Entregas disponíveis** (`GET /entregas/disponiveis?page=&size=`, só `ENTREGADOR`)
- Exige entregador `ATIVO` **e** disponível; senão `422`.
- Lista pedidos `PRONTO_PARA_RETIRADA` de todos os restaurantes, do mais antigo para o mais novo, paginada (`{ content, page, size, totalElements }`, padrão 20, máximo 100).
- Cada item mostra só: `codigo` do pedido, restaurante (nome e endereço completo), bairro e cidade da entrega, `taxaEntrega`, `formaPagamento`. **Nunca** o nome, o telefone nem o endereço completo do cliente, nem o `trocoPara`.

**Aceitar** (`POST /entregas/{codigo}/aceitar`, sem corpo)
- `{codigo}` é o `codigo` UUID do pedido. Exige entregador `ATIVO` e disponível (`422`). Pedido inexistente: `404`. Pedido que existe mas não está `PRONTO_PARA_RETIRADA` (por exemplo, já reservado ou ainda em preparo): `409`.
- `PRONTO_PARA_RETIRADA → ENTREGADOR_ATRIBUIDO` (ator `ENTREGADOR`), grava o `entregador` e `reservadoEm` no pedido. **Sem limite** de entregas ativas por entregador.
- Aceite duplo (dois entregadores ao mesmo tempo): exatamente um recebe `200`, o outro `409`; o histórico tem uma única transição a partir de `PRONTO_PARA_RETIRADA`.
- A resposta é o **detalhe da entrega** (abaixo).

**Detalhe da entrega** (resposta de aceitar, retirar, entregue e desistir; também `GET /entregas/{codigo}` do entregador atribuído)
- Mostra, ao entregador atribuído: restaurante (nome e endereço), **endereço de entrega completo**, `cliente` (nome e telefone, nunca CPF nem email), `formaPagamento`, `total`, `trocoPara` (dinheiro), `status` e `historico` resumido.

**Retirar** (`POST /entregas/{codigo}/retirar`): `ENTREGADOR_ATRIBUIDO → SAIU_PARA_ENTREGA`. **Entregue** (`POST /entregas/{codigo}/entregue`): `SAIU_PARA_ENTREGA → ENTREGUE`; o pagamento em dinheiro `PENDENTE` vira `PAGO` (PIX e cartão continuam `APROVADO`). Só o entregador atribuído age; outro entregador recebe `404`; fora do estado certo, `409`. Bloqueio do entregador não impede estas duas ações.

**Desistir** (`POST /entregas/{codigo}/desistir`; corpo opcional `{ "motivo": "..." }`, até 300 caracteres)
- Só em `ENTREGADOR_ATRIBUIDO` (depois de retirar: `409`). `ENTREGADOR_ATRIBUIDO → PRONTO_PARA_RETIRADA` (ator `ENTREGADOR`); o pedido volta a aparecer na lista; o entregador e `reservadoEm` do pedido são limpos. O histórico guarda quem desistiu e o motivo, se houver.

**Expiração da reserva** (job do `quarkus-scheduler`)
- Pedido em `ENTREGADOR_ATRIBUIDO` com `reservadoEm` há 15 minutos ou mais: `ENTREGADOR_ATRIBUIDO → PRONTO_PARA_RETIRADA` (ator `SISTEMA`, motivo "reserva expirada"), entregador e `reservadoEm` limpos.
- Prazo, atraso e intervalo em propriedades `delivery.reserva.*`. No perfil `test` o job fica desligado; os testes chamam o serviço com o instante que quiserem, como no PIX.

**Minhas entregas** (`GET /entregas/minhas?status=&page=&size=`, só `ENTREGADOR`): pedidos atribuídos a este entregador, do mais novo para o mais antigo, mesmo `CANCELADO` ou `ENTREGUE`. Mostra o resumo da seção "Detalhe da entrega" (o entregador já foi atribuído). Pedido que voltou à lista (desistência ou expiração) deixa de aparecer, porque deixou de ser dele.

**Cancelamentos durante a entrega:** o Admin cancela pedido em `ENTREGADOR_ATRIBUIDO` e `SAIU_PARA_ENTREGA` (já previsto); o pedido fica `CANCELADO` e continua ligado ao entregador (histórico), o pagamento é cancelado ou estornado como na fatia 4. `ENTREGUE` e `CANCELADO` são finais: cancelar de novo retorna `409`.

**Visibilidade**
- **Cliente** e **restaurante** veem `entregador` (`nome` e `veiculo`) no detalhe e no status do pedido a partir de `ENTREGADOR_ATRIBUIDO`; antes disso, e depois de uma desistência ou expiração, o campo some. Nunca CPF, email nem telefone do entregador.
- O histórico devolvido ao cliente continua sem ids nem emails.

**Concorrência:** `@Version` do pedido e do pagamento. Aceite duplo, aceite contra cancelamento do Admin e job de expiração contra retirada terminam em um vencedor e um `409` (o job ignora o conflito e reavalia no ciclo seguinte). Um pedido retirado nunca é devolvido pelo job.

**Máquina de estados** (continua em `pedido.avancarPara`)

| Transição | Quem | Observação |
|---|---|---|
| `PRONTO_PARA_RETIRADA → ENTREGADOR_ATRIBUIDO` | Entregador | aceite; grava entregador e `reservadoEm` |
| `ENTREGADOR_ATRIBUIDO → SAIU_PARA_ENTREGA` | Entregador (o atribuído) | retirada |
| `SAIU_PARA_ENTREGA → ENTREGUE` | Entregador (o atribuído) | dinheiro vira `PAGO` |
| `ENTREGADOR_ATRIBUIDO → PRONTO_PARA_RETIRADA` | Entregador (o atribuído) ou Sistema | desistência ou reserva expirada |
| qualquer não final `→ CANCELADO` | Admin | como antes |

Qualquer transição fora desta tabela e das tabelas das fatias anteriores retorna `409`.

**Arquitetura:** o módulo `entrega` ganha `EntregaService`; o módulo `pedido` guarda a máquina de estados e `entregador_id`/`reservado_em`. O `PedidoService` não acessa o repository de entregador: pede ao `EntregadorService` (por exemplo `buscarPorUsuario`, `exigirApto`). O `PAGO` do dinheiro acontece por CDI Event (`PedidoEntregue`) ouvido pelo módulo `pagamento`. O módulo `pagamento` continua sem conhecer o pedido.

**Dados:** migration `V5__entrega.sql`: em `pedido`, `reservado_em TIMESTAMPTZ` (nulo); `entregador_id` já existe e passa a ser mapeado; índice `(status, reservado_em)` para o job; o `CHECK` de status do pagamento já aceita `PAGO`. Dinheiro sempre `NUMERIC(10,2)`.

**Fora do escopo:** limite de entregas simultâneas, região, GPS, avaliação, repasse, SSE, notificações, reenvio automático a outro entregador.

## Endpoints

| Método e caminho | Perfil | Observação |
|---|---|---|
| `PATCH /admin/entregadores/{codigo}/status` | ADMIN | aprova ou bloqueia |
| `PATCH /entregadores/me/disponibilidade` | ENTREGADOR | só `ATIVO` |
| `GET /entregas/disponiveis?page=&size=` | ENTREGADOR | `ATIVO` e disponível; resumo |
| `POST /entregas/{codigo}/aceitar` | ENTREGADOR | reserva; detalhe completo |
| `POST /entregas/{codigo}/retirar` | ENTREGADOR (atribuído) | |
| `POST /entregas/{codigo}/entregue` | ENTREGADOR (atribuído) | dinheiro vira `PAGO` |
| `POST /entregas/{codigo}/desistir` | ENTREGADOR (atribuído) | motivo opcional |
| `GET /entregas/minhas?status=&page=&size=` | ENTREGADOR | inclui canceladas |
| `GET /entregas/{codigo}` | ENTREGADOR (atribuído) | detalhe |
| `GET /pedidos/{codigo}`, `GET /pedidos/{codigo}/status`, `GET /restaurantes/me/pedidos/{codigo}` | CLIENTE, RESTAURANTE | passam a trazer `entregador` |

## Exemplos de aceitação

| # | Ação | Resultado |
|---|---|---|
| E1 | Admin aprova entregador `PENDENTE_APROVACAO` | `200`, `ATIVO` |
| E2 | Admin bloqueia entregador `ATIVO`; depois reativa | `200` nas duas; bloqueado fica com `disponivel = false` |
| E3 | Admin tenta voltar entregador a `PENDENTE_APROVACAO`; código inexistente; token de ENTREGADOR | `409`; `404`; `403` |
| E4 | Entregador `PENDENTE_APROVACAO` liga disponibilidade | `422` |
| E5 | Entregador `ATIVO` liga e desliga disponibilidade | `200`, `disponivel` reflete |
| E6 | Entregador disponível lista os disponíveis (2 pedidos prontos de restaurantes diferentes) | só `PRONTO_PARA_RETIRADA`, mais antigo primeiro; traz restaurante, bairro e cidade da entrega, taxa e forma; **sem** nome, telefone, endereço completo do cliente nem troco |
| E7 | Entregador não disponível, pendente ou bloqueado lista ou aceita | `422` |
| E8 | Entregador aceita pedido pronto | `200`, `ENTREGADOR_ATRIBUIDO`; resposta com endereço completo, nome e telefone do cliente e `trocoPara` |
| E9 | O mesmo entregador aceita um segundo pedido sem concluir o primeiro | `200` (sem limite) |
| E10 | Entregador aceita pedido `EM_PREPARO` ou já reservado; pedido inexistente | `409`; `404` |
| E11 | Entregador atribuído retira, depois entrega pedido em dinheiro | `SAIU_PARA_ENTREGA`, depois `ENTREGUE`; pagamento `PENDENTE → PAGO`; histórico completo |
| E12 | Mesmo fluxo com pedido de cartão | `ENTREGUE`; pagamento continua `APROVADO` |
| E13 | Outro entregador retira, entrega, desiste ou consulta pedido que não é dele | `404` |
| E14 | `entregue` sem ter retirado; `retirar` duas vezes; `aceitar` pedido `ENTREGUE` | `409` |
| E15 | Entregador desiste antes de retirar, com e sem motivo | `200`, `PRONTO_PARA_RETIRADA`, entregador limpo, volta à lista; histórico guarda quem e o motivo |
| E16 | Entregador desiste depois de retirar | `409` |
| E17 | Reserva com `reservadoEm` de 16 minutos atrás, job roda | `PRONTO_PARA_RETIRADA`, histórico `SISTEMA` com "reserva expirada", volta à lista |
| E18 | Reserva de 5 minutos, job roda; pedido já retirado de 20 minutos, job roda | nada muda nos dois |
| E19 | Admin cancela pedido `ENTREGADOR_ATRIBUIDO`; depois o entregador consulta `minhas` | `CANCELADO` aparece em `minhas`; pagamento `CANCELADO` (dinheiro) ou `ESTORNADO` (cartão) |
| E20 | Admin cancela pedido `ENTREGUE` | `409`; pagamento continua `PAGO` |
| E21 | Cliente consulta o pedido já atribuído; e antes da atribuição | `entregador` com `nome` e `veiculo` (sem CPF, email, telefone); ausente antes |
| E22 | Restaurante consulta o pedido atribuído | também vê `entregador` (`nome`, `veiculo`) |
| E23 | Entregador bloqueado depois de aceitar | ainda retira, entrega e desiste; aceitar novo `422` |
| E24 | Sem token; cliente ou restaurante em `/entregas/*` | `401`; `403` |
| E25 | `GET /entregas/minhas?size=500` | `400` (`size`) |

**Casos em que implementações plausíveis divergem**
- **E26:** dois entregadores aceitam o mesmo pedido ao mesmo tempo. Esperado: exatamente um `200` e um `409`; histórico com **uma** transição a partir de `PRONTO_PARA_RETIRADA`; o pedido tem um único entregador. Uma implementação sem lock atribuiria ao último e daria `200` aos dois.
- **E27:** o job expira a reserva no instante em que o entregador retira. Esperado: um vence; se a retirada vencer, o job recebe conflito, ignora e o pedido fica `SAIU_PARA_ENTREGA`; nunca existe pedido `SAIU_PARA_ENTREGA` sem entregador. Uma implementação que limpa o entregador sem checar o status quebraria o vínculo.
- **E28:** o entregador desiste e outro aceita em seguida. Esperado: o novo aceite funciona, `reservadoEm` e entregador são os do novo, o histórico tem as três transições (aceite, desistência, aceite) e o primeiro entregador não vê mais o pedido em `minhas`.
- **E29:** o Admin bloqueia um entregador com duas entregas em andamento. Esperado: ele conclui as duas; só aceites novos são barrados. Uma implementação que bloqueia tudo travaria os pedidos no meio da rua.
- **E30:** o pedido em dinheiro é entregue enquanto o Admin tenta cancelá-lo. Esperado: um vence; nunca existe pedido `CANCELADO` com pagamento `PAGO`, nem `ENTREGUE` com pagamento `CANCELADO`.
- **E31:** a lista de disponíveis nunca traz dados do cliente, mesmo no corpo JSON bruto (nada de nome, telefone, logradouro ou número do cliente; só bairro e cidade).

## Verificação

| Comportamento | Interface pública | O que o check pega | O que deixa passar |
|---|---|---|---|
| Matriz de transições e atores, incluindo a volta `ENTREGADOR_ATRIBUIDO → PRONTO_PARA_RETIRADA` | teste unitário puro de `pedido.avancarPara` (matriz ampliada) | transição permitida a quem não devia, motivo ausente, entregador não limpo | banco e API |
| Regras do entregador (aprovação, disponibilidade, elegibilidade) | testes unitários do domínio e do service | `PENDENTE` ligando disponibilidade, bloqueio desligando a chave | autorização HTTP |
| Aprovação e disponibilidade E1 a E5 | `@QuarkusTest` + RestAssured, PostgreSQL 16 | status, `422`, `404`, perfis | — |
| Lista e privacidade E6, E7, E31 | `@QuarkusTest` varrendo o JSON bruto | dado do cliente vazando na lista | outros clientes de API |
| Fluxo E8 a E14, E20, E24 | `@QuarkusTest` com tokens de cliente, restaurante, entregador e Admin | status, `PAGO`, `404`, `409`, histórico | — |
| Desistência e expiração E15 a E18, E28 | `@QuarkusTest` chamando o serviço do job com o instante desejado | prazo, limpeza do entregador, volta à lista | agendamento real do `quarkus-scheduler` |
| Cancelamento durante a entrega E19, E30 | `@QuarkusTest` | pagamento cancelado ou estornado, `minhas` | — |
| Visibilidade do entregador E21, E22 | `@QuarkusTest` varrendo resposta de cliente e restaurante | CPF, email ou telefone do entregador vazando; campo aparecendo cedo | — |
| Concorrência E26, E27 | `@QuarkusTest`: determinístico (versão antiga numa transação) e duas threads | `@Version`, um vencedor, entregador único | contenção com vários nós |
| Migration `V5` | subir contra `postgres:16` com Flyway e `validate` | schema divergente, `entregador_id` mal mapeado | volume real |

**Checks humanos ou de runtime restantes:** rodar o app em `dev` com o job **ligado** e a reserva reduzida por propriedade, para ver uma reserva abandonada voltar sozinha; percorrer a jornada completa (cliente pede, restaurante aceita e marca pronto, entregador aceita, retira e entrega) e conferir o `PAGO` do dinheiro, o `entregador` na visão do cliente e os logs com o `codigo` do pedido e sem CPF, telefone, endereço nem token.

## Padrões assumidos (não bloqueiam)

- Aceitar e listar exigem `ATIVO` e disponível; o `422` leva uma mensagem em português dizendo qual das duas condições falhou.
- `GET /entregas/{codigo}` e as respostas de ação usam o mesmo "detalhe da entrega".
- O motivo de desistência é opcional; o da expiração é fixo ("reserva expirada").
- A lista de disponíveis ordena por `criadoEm` do pedido crescente (o mais antigo na frente), empate pelo id.
- O telefone do cliente é o do cadastro; o nome é o do usuário cliente.
- O instante `reservadoEm` usa `OffsetDateTime`, como o resto do projeto.
- O job roda a cada poucos segundos e usa o índice `(status, reservado_em)`; cada pedido na própria transação.

## Decisões em aberto

Nenhuma bloqueante nesta fatia. Fica registrado para depois: um teto de entregas simultâneas por entregador (hoje sem limite, mitigado pela expiração de 15 minutos) e o reenvio automático do pedido a outro entregador.
