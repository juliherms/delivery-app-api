package br.com.juliherms.pedido.api;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MotivoRequest(@Schema(examples = "Pedi o item errado") @NotBlank @Size(max = 300) String motivo) {
}
