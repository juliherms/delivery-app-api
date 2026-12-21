package br.com.juliherms.entrega.infra;

import br.com.juliherms.entrega.domain.Entregador;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class EntregadorRepository implements PanacheRepository<Entregador> {

    public boolean existePorCpf(String cpf) {
        return count("cpf", cpf) > 0;
    }

    public java.util.Optional<Entregador> buscarPorUsuario(java.util.UUID usuario) {
        return find("usuario.codigo", usuario).firstResultOptional();
    }

    public java.util.Optional<Entregador> buscarPorCodigo(java.util.UUID codigo) {
        return find("codigo", codigo).firstResultOptional();
    }
}
