package br.com.juliherms.pedido.application;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;
import java.time.Duration;

@ConfigMapping(prefix = "delivery.sse")
public interface AcompanhamentoConfig {

    /** Intervalo do comentário SSE que mantém a conexão viva. */
    @WithDefault("20s")
    Duration keepAlive();

    /** Sem nenhum evento real por este tempo, o servidor encerra o stream. */
    @WithDefault("30m")
    Duration tempoMaximo();
}
