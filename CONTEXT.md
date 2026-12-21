# Contexto de domínio — Delivery

Glossário da linguagem do domínio. Sem detalhes de implementação.

**Usuário** — pessoa com acesso à plataforma, identificada por email único e com exatamente um perfil.

**Perfil** — papel do usuário na plataforma: Cliente, Restaurante, Entregador ou Admin.

**Cliente** — usuário que navega no cardápio, faz pedidos, paga e acompanha a entrega.

**Restaurante** — estabelecimento cadastrado por um usuário dono, que mantém o cardápio e prepara pedidos. _Avoid_: loja, estabelecimento.

**Entregador** — usuário que aceita pedidos prontos, retira no restaurante e entrega ao cliente.

**Admin** — usuário da plataforma que aprova ou bloqueia restaurantes e entregadores.

**Aprovação** — decisão do Admin que torna um restaurante ou entregador recém-cadastrado apto a operar; antes dela, ele fica pendente.

**Cardápio** — conjunto de categorias de um restaurante, cada uma com seus produtos e preços.

**Categoria** — agrupamento de produtos dentro do cardápio de um restaurante, com ordem de exibição.

**Produto** — item vendável do cardápio, com preço e disponibilidade.

**Abertura** — estado do restaurante que indica se ele está recebendo pedidos agora (aberto ou fechado); só um restaurante aprovado pode abrir.

**Bloqueio** — decisão do Admin que tira um restaurante ou entregador de operação; um restaurante bloqueado fecha, sai da listagem e deixa de receber pedidos novos, sem cancelar os em andamento.

**Disponibilidade (do produto)** — indica se o produto pode ser pedido agora; produto indisponível não aparece no cardápio público.

**Ordem de exibição** — posição de uma categoria no cardápio; categorias com a mesma ordem aparecem por nome.

**Pedido** — compra de um cliente em um único restaurante, com itens, taxa de entrega, forma de pagamento e status. _Avoid_: ordem, compra.

**Item do pedido** — produto, quantidade e observação dentro de um pedido, com nome e preço copiados no momento da compra.

**Taxa de entrega** — valor cobrado do cliente pela entrega, definido pelo restaurante.

**Total** — soma dos itens do pedido mais a taxa de entrega.

**Status do pedido** — etapa do pedido na jornada: aguardando pagamento, confirmado, em preparo, pronto para retirada, entregador atribuído, saiu para entrega, entregue ou cancelado.

**Histórico de status** — registro de cada mudança de status do pedido, com quem fez, quando e, em recusa ou cancelamento, o motivo.

**Motivo** — justificativa obrigatória informada ao recusar ou cancelar um pedido, registrada no histórico e visível ao cliente.

**Aceite (do restaurante)** — ato do restaurante de aceitar um pedido confirmado e iniciar o preparo; vale para todas as formas de pagamento, inclusive dinheiro.

**Recusa** — ato do restaurante de rejeitar um pedido antes do preparo; exige motivo e cancela o pedido.

**Cancelamento** — encerramento do pedido antes da entrega, por cliente, restaurante, sistema ou admin; exige motivo.

**Reserva (de entrega)** — ato do entregador de aceitar um pedido pronto, ficando atribuído a ele, ainda sem ter retirado.

**Retirada** — ato do entregador de buscar o pedido reservado no restaurante e sair para entregar.

**Entrega** — etapa em que o pedido está com o entregador, da reserva até a conclusão. Um entregador pode ter várias ao mesmo tempo.

**Forma de pagamento** — como o cliente paga: dinheiro na entrega, PIX ou cartão de crédito.

**Pagamento** — cobrança de um pedido, com forma, valor e status. PIX e cartão são simulados.

**Status do pagamento** — pendente, aprovado, recusado, expirado, estornado ou cancelado (PIX ou dinheiro desistido antes de pagar); no dinheiro, pendente até a entrega, quando fica pago, ou cancelado se o pedido for cancelado antes.

**Troco para** — valor em dinheiro com que o cliente pretende pagar, para o entregador levar troco.

**Estorno** — devolução simulada do valor de um pagamento aprovado quando o pedido é cancelado.

**Snapshot** — cópia de preço, nome ou endereço guardada no pedido para que mudanças posteriores no cardápio ou no cadastro não alterem pedidos antigos.

**Código PIX** — texto copia-e-cola fictício gerado para um pedido pago por PIX; o cliente o "paga" até a expiração.

**Expiração do PIX** — fim do prazo de 15 minutos sem pagamento: o pagamento fica expirado e o pedido é cancelado pelo Sistema.

**Recusa do cartão** — resultado simulado de um cartão terminado em 0000: o pedido é criado já cancelado pelo Sistema e o pagamento fica recusado.

**Aguardando pagamento** — status do pedido PIX entre a criação e a aprovação do pagamento; o restaurante ainda não o vê.

**Disponibilidade (do entregador)** — chave que o entregador liga ou desliga para dizer se aceita novas entregas; só entregador aprovado a liga, e desligá-la não afeta entregas em andamento.

**Desistência (da reserva)** — ato do entregador de devolver um pedido reservado, ainda não retirado, para a lista de disponíveis.

**Expiração da reserva** — devolução automática, pelo Sistema, de um pedido reservado e não retirado em 15 minutos.

**Entregas disponíveis** — pedidos prontos para retirada que um entregador aprovado e disponível pode aceitar.


**Acompanhamento (do pedido)** — fluxo contínuo de eventos que o cliente dono assina para receber, em tempo real, cada mudança de status do pedido até ele ser entregue ou cancelado. _Avoid_: notificação (push), rastreamento (GPS).


**Verificação do e-mail** — confirmação, por um código enviado ao e-mail do cliente, de que ele é dono do endereço cadastrado; todo cliente novo nasce com o e-mail não verificado e só usa o aplicativo depois de verificá-lo. _Avoid_: ativação, confirmação de cadastro.

**MFA (verificação em duas etapas)** — segunda etapa do login do cliente: depois da senha correta, ele informa um código enviado ao seu e-mail para receber o acesso. _Avoid_: 2FA, OTP.

**Código de acesso** — número de 6 dígitos, de uso único e curta validade, enviado ao e-mail do cliente na verificação do e-mail e na MFA.

**Desafio** — tentativa de login do cliente que passou na senha e aguarda o código de acesso; expira, tem limite de tentativas erradas e é descartado ao ser concluído.
