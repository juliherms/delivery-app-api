package br.com.juliherms.pagamento.application;

import br.com.juliherms.pagamento.domain.Pagamento;
import br.com.juliherms.pagamento.infra.PagamentoRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.math.BigDecimal;
import java.util.Optional;

/** Chamado pelo módulo de pedido; participa da transação do chamador. */
@ApplicationScoped
public class PagamentoService {

    private final PagamentoRepository repository;

    public PagamentoService(PagamentoRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public Pagamento criarDinheiro(Long pedidoId, BigDecimal valor, BigDecimal trocoPara) {
        var pagamento = Pagamento.dinheiro(pedidoId, valor, trocoPara);
        repository.persist(pagamento);
        return pagamento;
    }

    @Transactional
    public void cancelarDoPedido(Long pedidoId) {
        repository.buscarPorPedido(pedidoId).ifPresent(Pagamento::cancelar);
    }

    @Transactional
    public Optional<Pagamento> buscarPorPedido(Long pedidoId) {
        return repository.buscarPorPedido(pedidoId);
    }
}
