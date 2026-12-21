package br.com.juliherms.entrega.api;

import br.com.juliherms.shared.StatusAprovacao;
import jakarta.validation.constraints.NotNull;

public record StatusEntregadorRequest(@NotNull StatusAprovacao status) {
}
