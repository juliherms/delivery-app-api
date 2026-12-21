package br.com.juliherms.support;

import jakarta.annotation.Priority;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Singleton;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

/**
 * Relógio dos testes: segue o relógio real, mais um deslocamento que o teste avança à vontade.
 * Substitui o {@code Clock} de produção; cada teste que o mexe deve chamar {@link #restaurar()}.
 */
@Alternative
@Priority(1)
@Singleton
public class RelogioControlavel extends Clock {

    private volatile Duration deslocamento = Duration.ZERO;

    public void avancar(Duration tempo) {
        deslocamento = deslocamento.plus(tempo);
    }

    public void restaurar() {
        deslocamento = Duration.ZERO;
    }

    @Override
    public ZoneId getZone() {
        return ZoneId.systemDefault();
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    @Override
    public Instant instant() {
        return Instant.now().plus(deslocamento);
    }
}
