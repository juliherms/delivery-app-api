package br.com.juliherms.auth.application;

import br.com.juliherms.auth.api.LoginResponse;
import br.com.juliherms.auth.api.RespostaLogin;
import br.com.juliherms.auth.domain.Perfil;
import br.com.juliherms.auth.domain.Usuario;
import br.com.juliherms.auth.infra.UsuarioRepository;
import br.com.juliherms.shared.NegocioException;
import io.quarkus.elytron.security.common.BcryptUtil;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

@ApplicationScoped
public class AuthService {

    private static final String MENSAGEM = "Credenciais inválidas.";
    /** Hash descartável: mantém o custo do bcrypt igual quando o email não existe (evita enumeração por tempo). */
    private static final String HASH_FALSO = BcryptUtil.bcryptHash("senha-descartavel");

    private final UsuarioRepository repository;
    private final TokenService tokens;
    private final MfaService mfa;

    public AuthService(UsuarioRepository repository, TokenService tokens, MfaService mfa) {
        this.repository = repository;
        this.tokens = tokens;
        this.mfa = mfa;
    }

    @Transactional
    public RespostaLogin login(String email, String senha) {
        var usuario = repository.buscarPorEmail(UsuarioService.normalizarEmail(email)).orElse(null);
        String hash = usuario != null ? usuario.getSenhaHash() : HASH_FALSO;
        boolean senhaConfere = BcryptUtil.matches(senha, hash);
        if (usuario == null || !senhaConfere || !usuario.isAtivo()) {
            throw NegocioException.naoAutenticado(MENSAGEM);
        }
        // Cliente passa pela MFA: a resposta é o desafio, não o token.
        if (usuario.getPerfil() == Perfil.CLIENTE) {
            return mfa.iniciar(usuario);
        }
        return resposta(usuario);
    }

    private LoginResponse resposta(Usuario usuario) {
        return new LoginResponse(tokens.emitir(usuario), tokens.expiracaoSegundos());
    }
}
