package br.com.juliherms.auth.application;

import br.com.juliherms.auth.domain.Perfil;
import br.com.juliherms.auth.domain.Usuario;
import br.com.juliherms.auth.infra.UsuarioRepository;
import br.com.juliherms.shared.CampoDuplicado;
import br.com.juliherms.shared.NegocioException;
import br.com.juliherms.shared.Violacoes;
import io.quarkus.elytron.security.common.BcryptUtil;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.PersistenceException;
import jakarta.transaction.Transactional;
import java.util.Locale;

/** Criação de usuários. Os módulos de cadastro (cliente, entregador, restaurante) chamam este serviço. */
@ApplicationScoped
public class UsuarioService {

    public static final int TAMANHO_MINIMO_SENHA = 8;

    private final UsuarioRepository repository;

    public UsuarioService(UsuarioRepository repository) {
        this.repository = repository;
    }

    public static String normalizarEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    @Transactional
    public Usuario buscarPorCodigo(java.util.UUID codigo) {
        return repository.buscarPorCodigo(codigo)
                .orElseThrow(() -> NegocioException.naoEncontrado("Usuário não encontrado."));
    }

    /** Para o cadastro apontar, numa só resposta, o e-mail e o documento repetidos. */
    @Transactional
    public boolean existeEmail(String email) {
        return repository.existePorEmail(normalizarEmail(email));
    }

    /** Participa da transação do chamador; se o cadastro posterior falhar, o usuário também é desfeito. */
    @Transactional
    public Usuario criar(String nome, String email, String senha, Perfil perfil) {
        if (senha == null || senha.length() < TAMANHO_MINIMO_SENHA) {
            throw new IllegalArgumentException("Senha deve ter no mínimo " + TAMANHO_MINIMO_SENHA + " caracteres");
        }
        String emailNormalizado = normalizarEmail(email);
        if (repository.existePorEmail(emailNormalizado)) {
            throw NegocioException.duplicado(CampoDuplicado.EMAIL);
        }
        var usuario = new Usuario(nome.trim(), emailNormalizado, BcryptUtil.bcryptHash(senha), perfil);
        try {
            repository.persistAndFlush(usuario);
        } catch (PersistenceException e) {
            // Corrida entre dois cadastros com o mesmo email: a constraint UNIQUE decide.
            if (Violacoes.ehUnicidade(e)) {
                throw NegocioException.duplicado(CampoDuplicado.EMAIL);
            }
            throw e;
        }
        return usuario;
    }
}
