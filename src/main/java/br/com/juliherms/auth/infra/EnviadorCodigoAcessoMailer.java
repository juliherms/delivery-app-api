package br.com.juliherms.auth.infra;

import br.com.juliherms.auth.application.EnviadorCodigoAcesso;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Duration;

/** Envia o código por e-mail (SMTP em produção; caixa em memória em dev e test). */
@ApplicationScoped
public class EnviadorCodigoAcessoMailer implements EnviadorCodigoAcesso {

    private final Mailer mailer;

    public EnviadorCodigoAcessoMailer(Mailer mailer) {
        this.mailer = mailer;
    }

    @Override
    public void enviar(String email, String codigo, Duration validade) {
        String corpo = """
                Seu código de acesso ao Delivery é %s.

                Ele vale por %d minutos e só pode ser usado uma vez.
                Se não foi você, ignore este e-mail e não compartilhe o código com ninguém.
                """.formatted(codigo, validade.toMinutes());
        mailer.send(Mail.withText(email, "Seu código de acesso", corpo));
    }
}
