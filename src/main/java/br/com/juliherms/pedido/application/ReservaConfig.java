package br.com.juliherms.pedido.application;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import java.time.Duration;

/** Prazo da reserva de entrega; o job fica desligado no perfil de teste (os testes chamam o serviço direto). */
@ConfigMapping(prefix = "delivery.reserva")
public interface ReservaConfig {

    /** Tempo máximo entre o aceite e a retirada; depois disso o pedido volta à lista. */
    @WithDefault("15m")
    Duration validade();
}
