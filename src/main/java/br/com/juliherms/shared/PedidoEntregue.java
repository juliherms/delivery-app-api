package br.com.juliherms.shared;

/** Evento CDI: o pedido foi entregue. O pagamento em dinheiro reage a ele (vira PAGO) sem conhecer o módulo de pedido. */
public record PedidoEntregue(Long pedidoId) {
}
