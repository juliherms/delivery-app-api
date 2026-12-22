package br.com.juliherms.auth.infra;

import br.com.juliherms.auth.domain.DesafioMfa;
import br.com.juliherms.auth.domain.Usuario;
import io.quarkus.hibernate.orm.panache.PanacheRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class DesafioMfaRepository implements PanacheRepository<DesafioMfa> {

    /**
     * Lê o desafio já com lock de escrita (SELECT ... FOR UPDATE) até o fim da transação. As operações que o
     * consomem ou alteram (verificar, reenviar) passam a ocorrer uma de cada vez: o segundo verificar com o código
     * certo encontra o desafio já apagado, e as tentativas erradas simultâneas são todas contadas. O {@code @Version}
     * da entidade continua como segunda defesa.
     */
    public Optional<DesafioMfa> buscarPorCodigoParaAtualizar(UUID codigo) {
        return find("codigo", codigo).withLock(LockModeType.PESSIMISTIC_WRITE).firstResultOptional();
    }

    /** Um desafio por usuário: um novo login descarta o anterior. */
    public void removerDoUsuario(Usuario usuario) {
        delete("usuario", usuario);
    }
}
