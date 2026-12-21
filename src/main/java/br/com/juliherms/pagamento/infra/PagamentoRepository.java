package br.com.juliherms.pagamento.infra;

import br.com.juliherms.pagamento.domain.FormaPagamento;
import br.com.juliherms.pagamento.domain.Pagamento;
import br.com.juliherms.pagamento.domain.StatusPagamento;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class PagamentoRepository implements PanacheRepository<Pagamento> {

    public Optional<Pagamento> buscarPorPedido(Long pedidoId) {
        return find("pedidoId", pedidoId).firstResultOptional();
    }

    public List<Pagamento> buscarPorPedidos(java.util.Collection<Long> pedidoIds) {
        return pedidoIds.isEmpty() ? List.of() : list("pedidoId in ?1", pedidoIds);
    }

    public Optional<Pagamento> buscarPorCodigo(UUID codigo) {
        return find("codigo", codigo).firstResultOptional();
    }

    /** Códigos dos PIX ainda pendentes, para o job (aprovar ou expirar). */
    public List<UUID> codigosPixPendentes() {
        return getEntityManager()
                .createQuery("select p.codigo from Pagamento p where p.forma = :forma and p.status = :status order by p.criadoEm", UUID.class)
                .setParameter("forma", FormaPagamento.PIX)
                .setParameter("status", StatusPagamento.PENDENTE)
                .getResultList();
    }
}
