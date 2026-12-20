package br.com.juliherms.pagamento.infra;

import br.com.juliherms.pagamento.domain.Pagamento;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;

@ApplicationScoped
public class PagamentoRepository implements PanacheRepository<Pagamento> {

    public Optional<Pagamento> buscarPorPedido(Long pedidoId) {
        return find("pedidoId", pedidoId).firstResultOptional();
    }
}
