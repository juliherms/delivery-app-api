package br.com.juliherms.restaurante.api;

import br.com.juliherms.shared.StatusAprovacao;
import jakarta.validation.constraints.NotNull;

public record StatusRequest(@NotNull StatusAprovacao status) {
}
