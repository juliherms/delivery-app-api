package br.com.juliherms.shared;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import java.time.Clock;

/** Relógio injetável: os testes o substituem para controlar validade e intervalos. */
@ApplicationScoped
public class RelogioProdutor {

    @Produces
    public Clock relogio() {
        return Clock.systemDefaultZone();
    }
}
