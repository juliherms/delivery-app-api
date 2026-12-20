package br.com.juliherms.pagamento.application;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import java.time.Duration;

/** Tempos da simulação de PIX; no perfil de teste o job fica desligado e os testes chamam o serviço direto. */
@ConfigMapping(prefix = "delivery.pix")
public interface PixConfig {

    /** Prazo para pagar; passado esse tempo o pagamento expira e o pedido é cancelado. */
    @WithDefault("15m")
    Duration validade();

    /** Quanto o job espera antes de "aprovar" o PIX sozinho. */
    @WithDefault("10s")
    Duration atrasoAprovacao();

    @WithDefault("true")
    boolean aprovacaoAutomatica();

    /** Intervalo do job (lido pela anotação do scheduler). */
    @WithDefault("5s")
    Duration intervalo();
}
