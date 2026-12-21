package br.com.juliherms.entrega.api;

import jakarta.validation.constraints.NotNull;

public record DisponibilidadeRequest(@NotNull(message = "não deve ser nulo") Boolean disponivel) {
}
