package br.com.juliherms.pagamento.domain;

/**
 * Ponto de troca para um gateway real: o resto do sistema só conhece esta interface.
 * O dinheiro não passa por processador (não há nada a processar até a entrega).
 */
public interface ProcessadorPagamento {

    boolean suporta(FormaPagamento forma);

    ResultadoPagamento processar(Pagamento pagamento);
}
