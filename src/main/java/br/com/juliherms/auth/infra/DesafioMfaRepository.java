package br.com.juliherms.auth.infra;

import br.com.juliherms.auth.domain.DesafioMfa;
import br.com.juliherms.auth.domain.Usuario;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class DesafioMfaRepository implements PanacheRepository<DesafioMfa> {

    public Optional<DesafioMfa> buscarPorCodigo(UUID codigo) {
        return find("codigo", codigo).firstResultOptional();
    }

    /** Um desafio por usuário: um novo login descarta o anterior. */
    public void removerDoUsuario(Usuario usuario) {
        delete("usuario", usuario);
    }
}
