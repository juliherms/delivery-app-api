package br.com.juliherms.pagamento.domain;

/** DINHEIRO: PENDENTE, PAGO (na entrega) ou CANCELADO. PIX e cartão: PENDENTE, APROVADO, RECUSADO, EXPIRADO, ESTORNADO. */
public enum StatusPagamento {
    PENDENTE, APROVADO, RECUSADO, EXPIRADO, ESTORNADO, PAGO, CANCELADO
}
