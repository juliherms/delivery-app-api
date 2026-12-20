package br.com.juliherms.auth.application;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

@ApplicationScoped
public class AdminInicializador {

    private final AdminInicialService service;

    public AdminInicializador(AdminInicialService service) {
        this.service = service;
    }

    void aoIniciar(@Observes StartupEvent evento) {
        service.garantirAdmin();
    }
}
