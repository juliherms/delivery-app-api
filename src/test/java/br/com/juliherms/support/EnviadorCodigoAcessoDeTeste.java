package br.com.juliherms.support;

import br.com.juliherms.auth.application.EnviadorCodigoAcesso;
import br.com.juliherms.auth.infra.EnviadorCodigoAcessoMailer;
import jakarta.annotation.Priority;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Singleton;
import java.time.Duration;

/**
 * Envio de código dos testes: delega ao adapter real (caixa em memória do mailer) e, quando mandado,
 * falha com uma mensagem cheia de dados sensíveis (host, e-mail e código), para provar que nada disso
 * vaza na resposta nem no log. Cada teste que o faz falhar deve chamar {@link #restaurar()}.
 */
@Alternative
@Priority(1)
@Singleton
public class EnviadorCodigoAcessoDeTeste implements EnviadorCodigoAcesso {

    public static final String HOST_INTERNO = "smtp.interno.exemplo:587";

    private final EnviadorCodigoAcessoMailer real;
    private volatile boolean falhar;

    public EnviadorCodigoAcessoDeTeste(EnviadorCodigoAcessoMailer real) {
        this.real = real;
    }

    public void falhar() {
        falhar = true;
    }

    public void restaurar() {
        falhar = false;
    }

    @Override
    public void enviar(String email, String codigo, Duration validade) {
        if (falhar) {
            throw new IllegalStateException(
                    HOST_INTERNO + " recusou a conexão ao enviar o código " + codigo + " para " + email);
        }
        real.enviar(email, codigo, validade);
    }
}
