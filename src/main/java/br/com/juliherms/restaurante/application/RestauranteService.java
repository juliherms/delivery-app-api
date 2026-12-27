package br.com.juliherms.restaurante.application;

import br.com.juliherms.auth.application.UsuarioService;
import br.com.juliherms.auth.domain.Perfil;
import br.com.juliherms.restaurante.api.CadastrarRestauranteRequest;
import br.com.juliherms.restaurante.domain.Restaurante;
import br.com.juliherms.restaurante.infra.RestauranteRepository;
import br.com.juliherms.shared.CampoDuplicado;
import br.com.juliherms.shared.Documentos;
import br.com.juliherms.shared.NegocioException;
import br.com.juliherms.shared.Pagina;
import br.com.juliherms.shared.StatusAprovacao;
import br.com.juliherms.shared.Violacoes;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.PersistenceException;
import jakarta.transaction.Transactional;
import java.util.ArrayList;
import java.util.UUID;
import org.jboss.logging.Logger;

@ApplicationScoped
public class RestauranteService {

    private static final Logger LOG = Logger.getLogger(RestauranteService.class);

    private final RestauranteRepository repository;
    private final UsuarioService usuarios;

    public RestauranteService(RestauranteRepository repository, UsuarioService usuarios) {
        this.repository = repository;
        this.usuarios = usuarios;
    }

    @Transactional
    public Restaurante cadastrar(CadastrarRestauranteRequest request) {
        String cnpj = Documentos.normalizarCnpj(request.cnpj());
        var repetidos = new ArrayList<CampoDuplicado>();
        if (usuarios.existeEmail(request.email())) {
            repetidos.add(CampoDuplicado.EMAIL);
        }
        if (repository.existePorCnpj(cnpj)) {
            repetidos.add(CampoDuplicado.CNPJ);
        }
        if (!repetidos.isEmpty()) {
            throw NegocioException.duplicado(repetidos);
        }
        var dono = usuarios.criar(request.nomeResponsavel(), request.email(), request.senha(), Perfil.RESTAURANTE);
        var restaurante = new Restaurante(dono, request.nomeRestaurante().trim(), cnpj,
                request.endereco().paraEntidade(), request.taxaEntrega());
        try {
            repository.persistAndFlush(restaurante);
        } catch (PersistenceException e) {
            if (Violacoes.ehUnicidade(e)) {
                throw NegocioException.duplicado(CampoDuplicado.CNPJ);
            }
            throw e;
        }
        LOG.infof("Restaurante cadastrado codigo=%s", restaurante.getCodigo());
        return restaurante;
    }

    @Transactional
    public Restaurante buscarDoDono(UUID codigoUsuario) {
        return repository.buscarPorDono(codigoUsuario)
                .orElseThrow(() -> NegocioException.naoEncontrado("Restaurante não encontrado."));
    }

    @Transactional
    public Restaurante buscarPorCodigo(UUID codigo) {
        return repository.buscarPorCodigo(codigo)
                .orElseThrow(() -> NegocioException.naoEncontrado("Restaurante não encontrado."));
    }

    @Transactional
    public Restaurante alterarAbertura(UUID codigoUsuario, boolean aberto) {
        var restaurante = buscarDoDono(codigoUsuario);
        if (aberto) {
            restaurante.abrir();
        } else {
            restaurante.fechar();
        }
        return restaurante;
    }

    @Transactional
    public Restaurante alterarStatus(UUID codigo, StatusAprovacao novo) {
        var restaurante = repository.buscarPorCodigo(codigo)
                .orElseThrow(() -> NegocioException.naoEncontrado("Restaurante não encontrado."));
        restaurante.alterarStatus(novo);
        LOG.infof("Restaurante %s agora está %s", codigo, novo);
        return restaurante;
    }

    @Transactional
    public Pagina<Restaurante> listarParaAdmin(StatusAprovacao status, int pagina, int tamanho) {
        return repository.listarPorStatus(status, pagina, tamanho);
    }

    @Transactional
    public Pagina<Restaurante> pesquisarAtivos(String nome, String cidade, int pagina, int tamanho) {
        return repository.pesquisarAtivos(nome, cidade, pagina, tamanho);
    }
}
