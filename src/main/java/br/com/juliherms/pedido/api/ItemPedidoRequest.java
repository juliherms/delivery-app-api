package br.com.juliherms.pedido.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** O preço nunca vem do cliente: é lido do cadastro do produto. */
public record ItemPedidoRequest(
        @NotNull UUID produtoCodigo,
        @NotNull @Min(1) @Max(20) Integer quantidade,
        @Size(max = 200) String observacao) {
}
