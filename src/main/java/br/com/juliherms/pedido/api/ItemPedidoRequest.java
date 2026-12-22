package br.com.juliherms.pedido.api;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** O preço nunca vem do cliente: é lido do cadastro do produto. */
public record ItemPedidoRequest(
        @Schema(examples = "7a9d1c2b-3e4f-4a5b-8c6d-0e1f2a3b4c5d") @NotNull UUID produtoCodigo,
        @Schema(examples = "2", description = "De 1 a 20.") @NotNull @Min(1) @Max(20) Integer quantidade,
        @Schema(examples = "Sem cebola") @Size(max = 200) String observacao) {
}
