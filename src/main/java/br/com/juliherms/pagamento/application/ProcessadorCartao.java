package br.com.juliherms.pagamento.application;

import br.com.juliherms.pagamento.domain.FormaPagamento;
import br.com.juliherms.pagamento.domain.Pagamento;
import br.com.juliherms.pagamento.domain.ProcessadorPagamento;
import br.com.juliherms.pagamento.domain.ResultadoPagamento;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.UUID;

/**
 * Simulação síncrona. Regra de teste: cartão terminado em 0000 é recusado; os demais são aprovados.
 * Decide só pelos 4 últimos dígitos: o número completo nunca chega até aqui.
 */
@ApplicationScoped
public class ProcessadorCartao implements ProcessadorPagamento {

    static final String FINAL_RECUSADO = "0000";

    @Override
    public boolean suporta(FormaPagamento forma) {
        return forma == FormaPagamento.CARTAO_CREDITO;
    }

    @Override
    public ResultadoPagamento processar(Pagamento pagamento) {
        if (FINAL_RECUSADO.equals(pagamento.getUltimos4Digitos())) {
            return ResultadoPagamento.recusado();
        }
        return ResultadoPagamento.aprovado("SIM-" + UUID.randomUUID().toString().substring(0, 12));
    }
}
