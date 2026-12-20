package br.com.juliherms.pedido.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MotivoRequest(@NotBlank @Size(max = 300) String motivo) {
}
