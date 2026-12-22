package br.com.juliherms.pedido.api;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
import br.com.juliherms.pedido.domain.StatusPedido;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Primeiro evento do acompanhamento: onde o pedido está agora. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EstadoAtualResponse(
        @Schema(description = "Código do pedido.") UUID codigo,
        @Schema(description = "Status do pedido ao conectar.", examples = "EM_PREPARO") StatusPedido status,
        @Schema(description = "Entregador, a partir de ENTREGADOR_ATRIBUIDO.") PedidoResponse.EntregadorRef entregador,
        @Schema(description = "Instante da última alteração do pedido.") OffsetDateTime atualizadoEm) {
}
