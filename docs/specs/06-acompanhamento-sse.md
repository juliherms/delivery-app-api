# Fatia 6 — Acompanhamento do pedido em tempo real (SSE)

**Status: PRONTO PARA IMPLEMENTAÇÃO.** As decisões bloqueantes foram resolvidas no alinhamento. Os padrões assumidos estão na seção final.

Depende das fatias 1 a 5 (pedido, máquina de estados, histórico e entregador).

## Problema e resultado

Hoje o cliente acompanha o pedido consultando `GET /pedidos/{codigo}/status` repetidas vezes. Ao fim desta fatia: o cliente abre **uma** conexão `text/event-stream` e recebe o estado atual e, depois, cada mudança de status do pedido até ele ser entregue ou cancelado.

Fora desta fatia: stream para restaurante, entregador ou Admin; retomada com `Last-Event-ID`; entrega entre várias instâncias (broker); push/notificações; GPS; front-end.

## User stories

1. **US-1** — Como cliente, abro o acompanhamento do meu pedido e recebo na hora o status atual.
2. **US-2** — Como cliente, recebo um evento a cada mudança de status do meu pedido, com quem mudou e o motivo, quando houver.
3. **US-3** — Como cliente, vejo no evento quem está entregando (nome e veículo) a partir da atribuição.
4. **US-4** — Como cliente, tenho o stream encerrado quando o pedido chega a `ENTREGUE` ou `CANCELADO`.
5. **US-5** — Como plataforma, só o cliente dono acompanha o pedido, e a conexão ociosa recebe keep-alive e não vaza recursos.

## Decisões e escopo

**Endpoint:** `GET /api/v1/pedidos/{codigo}/acompanhamento`, `Produces: text/event-stream`, `@RolesAllowed("CLIENTE")`. Autenticação só por `Authorization: Bearer` (sem `?token=`, para não pôr o JWT em URL e logs).

**Posse:** pedido de outro cliente ou inexistente: `404` (resposta Problem Details, **antes** de abrir o stream). Sem token `401`; restaurante, entregador ou Admin `403`.

**Eventos** (campo SSE `event:` = `status`; `data:` = JSON em `camelCase`):
- Estado atual, enviado logo ao conectar: `{ "codigo", "status", "entregador"? , "atualizadoEm" }`.
- Transição: `{ "codigo", "statusAnterior", "statusNovo", "alteradoPor", "motivo"?, "alteradoEm", "entregador"? }`.
- `entregador` (`nome`, `veiculo`; nunca CPF, email nem telefone) aparece quando o pedido tem entregador e some quando a desistência ou a expiração o libera.
- Keep-alive: comentário SSE (`: keep-alive`) a cada `delivery.sse.keep-alive` (padrão 20s).

**Encerramento:** o servidor fecha o stream depois de enviar um evento com `statusNovo` `ENTREGUE` ou `CANCELADO`. Conectar a um pedido já finalizado envia o estado atual e fecha. O cliente que desconecta libera a assinatura. Conexão sem nenhum evento real por `delivery.sse.tempo-maximo` (padrão 30m) é encerrada pelo servidor.

**Origem dos eventos:** toda transição do pedido dispara um CDI Event (`PedidoStatusAlterado`) **depois do commit** (`@Observes(during = AFTER_SUCCESS)`); transição que sofre rollback ou conflito de versão **não** emite nada. O módulo `pedido` publica o evento; um componente de acompanhamento (broadcast em memória, por `codigo` do pedido) o entrega às conexões abertas.

**Limitação conhecida:** a assinatura vive na memória da instância; com várias instâncias, o cliente só recebe as transições feitas na instância em que conectou. `GET /pedidos/{codigo}/status` segue como fonte de verdade.

**Corrida entre o estado inicial e as transições:** a assinatura é registrada **antes** de ler o estado atual, e um evento de transição mais antigo que o estado enviado é descartado; assim, nenhuma transição entre a leitura e o registro se perde nem chega fora de ordem.

**Logs:** abertura e fechamento do stream com o `codigo` do pedido; nunca token nem dados do cliente.

**Configuração:** `delivery.sse.keep-alive` (20s), `delivery.sse.tempo-maximo` (30m). Sem dependência nova: `quarkus-rest` com `Multi` do Mutiny.

## Exemplos de aceitação

| # | Ação | Resultado |
|---|---|---|
| S1 | Cliente dono conecta a pedido `CONFIRMADO` | primeiro evento `status` com `status = CONFIRMADO`; conexão fica aberta |
| S2 | Com o stream aberto, o restaurante aceita o pedido | evento com `statusAnterior = CONFIRMADO`, `statusNovo = EM_PREPARO`, `alteradoPor = RESTAURANTE` |
| S3 | Restaurante marca pronto; entregador aceita | eventos `PRONTO_PARA_RETIRADA` e `ENTREGADOR_ATRIBUIDO`; o segundo traz `entregador` (`nome`, `veiculo`) |
| S4 | Entregador retira e entrega | eventos `SAIU_PARA_ENTREGA` e `ENTREGUE`; depois do último o servidor fecha o stream |
| S5 | Cliente conecta a pedido já `ENTREGUE` ou `CANCELADO` | recebe um evento com o estado atual e a conexão fecha |
| S6 | Cliente cancela com o stream aberto, motivo "Desisti" | evento `CANCELADO` com `alteradoPor = CLIENTE`, `motivo = "Desisti"`; stream fecha |
| S7 | Entregador desiste com o stream aberto | evento `PRONTO_PARA_RETIRADA` com `alteradoPor = ENTREGADOR`; evento **sem** `entregador` |
| S8 | Expiração da reserva (job) com o stream aberto | evento `PRONTO_PARA_RETIRADA`, `alteradoPor = SISTEMA`, `motivo = "reserva expirada"` |
| S9 | Outro cliente; pedido inexistente; UUID inválido | `404` Problem Details, sem abrir stream |
| S10 | Sem token; restaurante, entregador ou Admin | `401`; `403` |
| S11 | Dois clientes conectados a pedidos diferentes; um pedido muda | só o stream do pedido que mudou recebe o evento |
| S12 | Pagamento PIX aprovado pelo job/simulação com o stream aberto em `AGUARDANDO_PAGAMENTO` | evento `CONFIRMADO` com `alteradoPor = SISTEMA` |

**Casos em que implementações plausíveis divergem**
- **S13 (rollback):** uma transição falha por conflito de versão (ex.: aceite duplo, cancelamento concorrente). Esperado: o stream **não** recebe evento da transição que perdeu; só da vencedora. Uma implementação que dispara o evento antes do commit mostraria um status que nunca existiu.
- **S14 (corrida na abertura):** o pedido muda entre a leitura do estado atual e o registro da assinatura. Esperado: nenhuma transição perdida e nenhuma fora de ordem (o cliente nunca vê um status mais antigo depois de um mais novo). Uma implementação que lê o estado e só depois se inscreve perde a transição.
- **S15 (vazamento):** o cliente desconecta no meio. Esperado: a assinatura é removida e transições seguintes não acumulam nada em memória. Uma implementação que guarda o emissor num mapa sem limpar vazaria uma entrada por conexão.
- **S16 (privacidade):** o JSON bruto dos eventos nunca traz CPF, email ou telefone do entregador, nem dados de pagamento, nem dados do restaurante além do status.

## Verificação

| Comportamento | Interface pública | O que o check pega | O que deixa passar |
|---|---|---|---|
| Eventos S1 a S8, S12 | `@QuarkusTest` abrindo o stream com cliente HTTP de verdade (Vert.x `WebClient`/`HttpClient` do JDK com `Authorization`), disparando as ações por RestAssured e lendo as linhas `event:`/`data:` | ordem, conteúdo, `entregador` aparecendo e sumindo, fechamento no estado final | navegador real |
| Posse e perfis S9, S10 | `@QuarkusTest` + RestAssured (resposta antes do stream) | `404` em vez de stream vazio, `401`, `403` | — |
| Isolamento S11 | dois streams, uma ação | evento no pedido errado | — |
| Rollback e conflito S13 | determinístico (`QuarkusTransaction.requiringNew` + `AtomicReference`, como na fatia 5) | evento antes do commit | — |
| Corrida na abertura S14 | teste do componente de broadcast com ordenação por `alteradoEm`/versão | transição perdida ou fora de ordem | corrida real de rede |
| Vazamento S15 | teste do componente: conectar, cancelar a assinatura, contar assinaturas | entrada que não sai do mapa | — |
| Privacidade S16 | varredura do JSON bruto dos eventos | CPF, email, telefone | — |
| Keep-alive e tempo máximo | teste do componente com valores pequenos por propriedade | ausência de keep-alive, stream eterno | proxies reais |

**Checks humanos ou de runtime restantes:** rodar em `dev` e acompanhar com `curl -N -H "Authorization: Bearer …"` uma jornada completa (cliente pede; restaurante aceita e marca pronto; entregador aceita, retira e entrega), conferindo os eventos, o fechamento no `ENTREGUE` e os logs com o `codigo` do pedido e sem token; abrir e derrubar a conexão e ver a assinatura sumir.

## Padrões assumidos (não bloqueiam)

- Nome do evento SSE é sempre `status`; formato de data ISO-8601 com fuso, como no resto da API.
- Keep-alive de 20s e tempo máximo de 30 min, configuráveis (`delivery.sse.*`); no perfil `test` os testes usam valores pequenos.
- Nenhuma tabela nova e nenhuma migration: o histórico já guarda tudo.
- O evento de transição reaproveita os nomes dos campos de `HistoricoStatusPedido`.
