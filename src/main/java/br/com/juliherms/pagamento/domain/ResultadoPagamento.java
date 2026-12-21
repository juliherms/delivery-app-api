package br.com.juliherms.pagamento.domain;

/** Resultado do processamento: {@code PENDENTE} (PIX aguardando), {@code APROVADO} ou {@code RECUSADO}. */
public record ResultadoPagamento(StatusPagamento status, String transacaoId, String codigoPix) {

    public static ResultadoPagamento pendente(String codigoPix) {
        return new ResultadoPagamento(StatusPagamento.PENDENTE, null, codigoPix);
    }

    public static ResultadoPagamento aprovado(String transacaoId) {
        return new ResultadoPagamento(StatusPagamento.APROVADO, transacaoId, null);
    }

    public static ResultadoPagamento recusado() {
        return new ResultadoPagamento(StatusPagamento.RECUSADO, null, null);
    }
}
