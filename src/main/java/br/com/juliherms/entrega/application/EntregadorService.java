package br.com.juliherms.entrega.application;

import br.com.juliherms.auth.application.UsuarioService;
import br.com.juliherms.auth.domain.Perfil;
import br.com.juliherms.entrega.api.CadastrarEntregadorRequest;
import br.com.juliherms.entrega.domain.Entregador;
import br.com.juliherms.entrega.infra.EntregadorRepository;
import br.com.juliherms.shared.CampoDuplicado;
import br.com.juliherms.shared.Documentos;
import br.com.juliherms.shared.NegocioException;
import br.com.juliherms.shared.StatusAprovacao;
import br.com.juliherms.shared.Violacoes;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.PersistenceException;
import jakarta.transaction.Transactional;
import java.util.ArrayList;
import java.util.UUID;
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
        var repetidos = new ArrayList<CampoDuplicado>();
        if (usuarios.existeEmail(request.email())) {
            repetidos.add(CampoDuplicado.EMAIL);
        }
        if (repository.existePorCpf(cpf)) {
            repetidos.add(CampoDuplicado.CPF);
        }
        if (!repetidos.isEmpty()) {
            throw NegocioException.duplicado(repetidos);
        }
        var usuario = usuarios.criar(request.nome(), request.email(), request.senha(), Perfil.ENTREGADOR);
        var entregador = new Entregador(usuario, cpf, request.veiculo().trim());
        try {
            repository.persistAndFlush(entregador);
        } catch (PersistenceException e) {
            if (Violacoes.ehUnicidade(e)) {
                throw NegocioException.duplicado(CampoDuplicado.CPF);
            }
            throw e;
        }
        LOG.infof("Entregador cadastrado codigo=%s cpf=%s", entregador.getCodigo(), Documentos.mascararCpf(cpf));
        return entregador;
    }

    /** O entregador logado. Um usuário ENTREGADOR sempre tem cadastro; sem ele, é como se não existisse. */
    @Transactional
    public Entregador buscarPorUsuario(UUID usuario) {
        return repository.buscarPorUsuario(usuario)
                .orElseThrow(() -> NegocioException.naoEncontrado("Entregador não encontrado."));
    }

    /** O Admin aprova ou bloqueia. Bloquear desliga a disponibilidade; entregas em andamento seguem. */
    @Transactional
    public Entregador alterarStatus(UUID codigo, StatusAprovacao novo) {
        var entregador = repository.buscarPorCodigo(codigo)
                .orElseThrow(() -> NegocioException.naoEncontrado("Entregador não encontrado."));
        entregador.alterarStatus(novo);
        LOG.infof("Entregador %s agora está %s", entregador.getCodigo(), novo);
        return entregador;
    }

    @Transactional
    public Entregador alterarDisponibilidade(UUID usuario, boolean disponivel) {
        var entregador = buscarPorUsuario(usuario);
        entregador.alterarDisponibilidade(disponivel);
        LOG.infof("Entregador %s disponível=%s", entregador.getCodigo(), disponivel);
        return entregador;
    }
}
