package br.com.juliherms.pagamento.domain;

/** Evento CDI: o pedido reage a ele (confirma) sem o módulo de pagamento conhecer o pedido. */
public record PagamentoAprovado(Long pedidoId) {
}
