package br.com.juliherms.pagamento.application;

import br.com.juliherms.pagamento.domain.FormaPagamento;
import br.com.juliherms.pagamento.domain.Pagamento;
import br.com.juliherms.pagamento.domain.ProcessadorPagamento;
import br.com.juliherms.pagamento.domain.ResultadoPagamento;
import jakarta.enterprise.context.ApplicationScoped;

/** Simulação: gera um código copia-e-cola fictício e deixa o pagamento PENDENTE (a aprovação vem depois). */
@ApplicationScoped
public class ProcessadorPix implements ProcessadorPagamento {

    @Override
    public boolean suporta(FormaPagamento forma) {
        return forma == FormaPagamento.PIX;
    }

    @Override
    public ResultadoPagamento processar(Pagamento pagamento) {
        String codigo = pagamento.getCodigo().toString().replace("-", "");
        return ResultadoPagamento.pendente("00020126SIMULADO" + codigo + "5204000053039865802BR6304" + codigo.substring(0, 4).toUpperCase());
    }
}
