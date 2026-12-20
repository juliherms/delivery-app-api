package br.com.juliherms.auth.application;

import br.com.juliherms.auth.domain.Usuario;
import io.smallrye.jwt.build.Jwt;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Duration;
import java.util.Set;
import org.eclipse.microprofile.config.inject.ConfigProperty;

@ApplicationScoped
public class TokenService {

    private final String issuer;
    private final long expiracaoSegundos;

    public TokenService(@ConfigProperty(name = "mp.jwt.verify.issuer") String issuer,
            @ConfigProperty(name = "delivery.jwt.expiracao-segundos") long expiracaoSegundos) {
        this.issuer = issuer;
        this.expiracaoSegundos = expiracaoSegundos;
    }

    public long expiracaoSegundos() {
        return expiracaoSegundos;
    }

    /** Claims: sub (código do usuário), groups (perfil) e email. */
    public String emitir(Usuario usuario) {
        return Jwt.issuer(issuer)
                .subject(usuario.getCodigo().toString())
                .groups(Set.of(usuario.getPerfil().name()))
                .claim("email", usuario.getEmail())
                .expiresIn(Duration.ofSeconds(expiracaoSegundos))
                .sign();
    }
}
