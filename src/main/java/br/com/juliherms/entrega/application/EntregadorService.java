package br.com.juliherms.entrega.application;

import br.com.juliherms.auth.application.UsuarioService;
import br.com.juliherms.auth.domain.Perfil;
import br.com.juliherms.entrega.api.CadastrarEntregadorRequest;
import br.com.juliherms.entrega.domain.Entregador;
import br.com.juliherms.entrega.infra.EntregadorRepository;
import br.com.juliherms.shared.Documentos;
import br.com.juliherms.shared.NegocioException;
import br.com.juliherms.shared.Violacoes;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.PersistenceException;
import jakarta.transaction.Transactional;
import org.jboss.logging.Logger;

@ApplicationScoped
public class EntregadorService {

    private static final Logger LOG = Logger.getLogger(EntregadorService.class);

    private final EntregadorRepository repository;
    private final UsuarioService usuarios;

    public EntregadorService(EntregadorRepository repository, UsuarioService usuarios) {
        this.repository = repository;
        this.usuarios = usuarios;
    }

    @Transactional
    public Entregador cadastrar(CadastrarEntregadorRequest request) {
        String cpf = Documentos.somenteDigitos(request.cpf());
        if (repository.existePorCpf(cpf)) {
            throw NegocioException.conflito("CPF já cadastrado.");
        }
        var usuario = usuarios.criar(request.nome(), request.email(), request.senha(), Perfil.ENTREGADOR);
        var entregador = new Entregador(usuario, cpf, request.veiculo().trim());
        try {
            repository.persistAndFlush(entregador);
        } catch (PersistenceException e) {
            if (Violacoes.ehUnicidade(e)) {
                throw NegocioException.conflito("CPF já cadastrado.");
            }
            throw e;
        }
        LOG.infof("Entregador cadastrado codigo=%s cpf=%s", entregador.getCodigo(), Documentos.mascararCpf(cpf));
        return entregador;
    }
}
