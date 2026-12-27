package br.com.juliherms.cliente.application;

import br.com.juliherms.auth.application.UsuarioService;
import br.com.juliherms.auth.domain.Perfil;
import br.com.juliherms.cliente.api.AtualizarClienteRequest;
import br.com.juliherms.cliente.api.CadastrarClienteRequest;
import br.com.juliherms.cliente.domain.Cliente;
import br.com.juliherms.cliente.infra.ClienteRepository;
import br.com.juliherms.shared.CampoDuplicado;
import br.com.juliherms.shared.Documentos;
import br.com.juliherms.shared.NegocioException;
import br.com.juliherms.shared.Violacoes;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.PersistenceException;
import jakarta.transaction.Transactional;
import java.util.ArrayList;
import java.util.UUID;
import org.jboss.logging.Logger;

@ApplicationScoped
public class ClienteService {

    private static final Logger LOG = Logger.getLogger(ClienteService.class);

    private final ClienteRepository repository;
    private final UsuarioService usuarios;

    public ClienteService(ClienteRepository repository, UsuarioService usuarios) {
        this.repository = repository;
        this.usuarios = usuarios;
    }

    @Transactional
    public Cliente cadastrar(CadastrarClienteRequest request) {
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
        var usuario = usuarios.criar(request.nome(), request.email(), request.senha(), Perfil.CLIENTE);
        var cliente = new Cliente(usuario, cpf, request.telefone().trim(), request.endereco().paraEntidade());
        try {
            repository.persistAndFlush(cliente);
        } catch (PersistenceException e) {
            if (Violacoes.ehUnicidade(e)) {
                throw NegocioException.duplicado(CampoDuplicado.CPF);
            }
            throw e;
        }
        LOG.infof("Cliente cadastrado codigo=%s cpf=%s", cliente.getCodigo(), Documentos.mascararCpf(cpf));
        return cliente;
    }

    @Transactional
    public Cliente buscarPorUsuario(UUID codigoUsuario) {
        return repository.buscarPorUsuario(codigoUsuario)
                .orElseThrow(() -> NegocioException.naoEncontrado("Cliente não encontrado."));
    }

    @Transactional
    public Cliente atualizar(UUID codigoUsuario, AtualizarClienteRequest request) {
        var cliente = buscarPorUsuario(codigoUsuario);
        cliente.atualizar(request.nome().trim(), request.telefone().trim());
        return cliente;
    }
}
