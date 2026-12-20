package br.com.juliherms.auth.application;

import br.com.juliherms.auth.domain.Perfil;
import br.com.juliherms.auth.infra.UsuarioRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

@ApplicationScoped
public class AdminInicialService {

    private static final Logger LOG = Logger.getLogger(AdminInicialService.class);

    private final UsuarioRepository repository;
    private final UsuarioService usuarios;
    private final String email;
    private final String senhaInicial;

    public AdminInicialService(UsuarioRepository repository, UsuarioService usuarios,
            @ConfigProperty(name = "delivery.admin.email", defaultValue = "") String email,
            @ConfigProperty(name = "delivery.admin.senha-inicial", defaultValue = "") String senhaInicial) {
        this.repository = repository;
        this.usuarios = usuarios;
        this.email = email;
        this.senhaInicial = senhaInicial;
    }

    /** Cria o ADMIN somente se ainda não existir nenhum. Nunca sobrescreve um admin existente. */
    @Transactional
    public boolean garantirAdmin() {
        if (repository.existeComPerfil(Perfil.ADMIN)) {
            return false;
        }
        if (email.isBlank() || senhaInicial.isBlank()) {
            LOG.warn("Nenhum ADMIN existe e ADMIN_EMAIL/ADMIN_SENHA_INICIAL não foram definidos.");
            return false;
        }
        usuarios.criar("Administrador", email, senhaInicial, Perfil.ADMIN);
        LOG.info("ADMIN inicial criado.");
        return true;
    }
}
