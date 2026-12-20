package br.com.juliherms.restaurante.api;

import jakarta.validation.constraints.NotNull;

public record AberturaRequest(@NotNull Boolean aberto) {
}
