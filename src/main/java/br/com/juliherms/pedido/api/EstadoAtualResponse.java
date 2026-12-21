package br.com.juliherms.pedido.api;

import br.com.juliherms.pedido.domain.StatusPedido;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Primeiro evento do acompanhamento: onde o pedido está agora. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EstadoAtualResponse(UUID codigo, StatusPedido status, PedidoResponse.EntregadorRef entregador,
        OffsetDateTime atualizadoEm) {
}
