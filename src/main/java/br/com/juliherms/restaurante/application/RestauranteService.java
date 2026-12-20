package br.com.juliherms.restaurante.application;

import br.com.juliherms.auth.application.UsuarioService;
import br.com.juliherms.auth.domain.Perfil;
import br.com.juliherms.restaurante.api.CadastrarRestauranteRequest;
import br.com.juliherms.restaurante.domain.Restaurante;
import br.com.juliherms.restaurante.infra.RestauranteRepository;
import br.com.juliherms.shared.Documentos;
import br.com.juliherms.shared.NegocioException;
import br.com.juliherms.shared.Violacoes;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.PersistenceException;
import jakarta.transaction.Transactional;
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
        String cnpj = Documentos.somenteDigitos(request.cnpj());
        if (repository.existePorCnpj(cnpj)) {
            throw NegocioException.conflito("CNPJ já cadastrado.");
        }
        var dono = usuarios.criar(request.nomeResponsavel(), request.email(), request.senha(), Perfil.RESTAURANTE);
        var restaurante = new Restaurante(dono, request.nomeRestaurante().trim(), cnpj,
                request.endereco().paraEntidade(), request.taxaEntrega());
        try {
            repository.persistAndFlush(restaurante);
        } catch (PersistenceException e) {
            if (Violacoes.ehUnicidade(e)) {
                throw NegocioException.conflito("CNPJ já cadastrado.");
            }
            throw e;
        }
        LOG.infof("Restaurante cadastrado codigo=%s", restaurante.getCodigo());
        return restaurante;
    }
}
