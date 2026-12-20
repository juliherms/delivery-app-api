package br.com.juliherms.cliente.infra;

import br.com.juliherms.cliente.domain.Cliente;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class ClienteRepository implements PanacheRepository<Cliente> {

    public boolean existePorCpf(String cpf) {
        return count("cpf", cpf) > 0;
    }

    public Optional<Cliente> buscarPorUsuario(UUID codigoUsuario) {
        return find("usuario.codigo", codigoUsuario).firstResultOptional();
    }
}
