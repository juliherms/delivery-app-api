package br.com.juliherms.pedido.api;

import br.com.juliherms.pedido.application.PedidoService;
import br.com.juliherms.pedido.domain.StatusPedido;
import br.com.juliherms.shared.Pagina;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/restaurantes/me/pedidos")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("RESTAURANTE")
@Tag(name = "Pedidos (restaurante)", description = "O restaurante vê os pedidos confirmados, aceita, marca como pronto ou "
        + "recusa. Pedido AGUARDANDO_PAGAMENTO não aparece (404) até ser confirmado; pedido de outro restaurante "
        + "também responde 404.")
public class RestaurantePedidoResource {

    private final PedidoService service;
    private final JsonWebToken jwt;

    public RestaurantePedidoResource(PedidoService service, JsonWebToken jwt) {
        this.service = service;
        this.jwt = jwt;
    }

    @GET
    @Operation(summary = "Lista os pedidos do restaurante",
            description = "Paginada, do pedido mais novo para o mais antigo. Não inclui pedidos AGUARDANDO_PAGAMENTO.")
    public Pagina<PedidoResumoResponse> listar(
            @Parameter(description = "Filtra pelo status do pedido.") @QueryParam("status") StatusPedido status,
            @Parameter(description = "Página, a partir de 0.") @QueryParam("page") @DefaultValue("0") @Min(0) int page,
            @Parameter(description = "Itens por página (de 1 a 100).")
            @QueryParam("size") @DefaultValue("20") @Min(1) @Max(Pagina.TAMANHO_MAXIMO) int size) {
        return service.listarDoRestaurante(dono(), status, page, size);
    }

    @GET
    @Path("/{codigo}")
    @Operation(summary = "Consulta um pedido do restaurante")
    @APIResponse(responseCode = "200", description = "Pedido com itens, endereço, valores e pagamento.",
            content = @Content(schema = @Schema(implementation = PedidoResponse.class)))
    @APIResponse(responseCode = "404", description = "Pedido inexistente, de outro restaurante ou ainda AGUARDANDO_PAGAMENTO.")
    public PedidoResponse detalhe(@PathParam("codigo") UUID codigo) {
        return service.detalheDoRestaurante(dono(), codigo);
    }

    @POST
    @Path("/{codigo}/aceitar")
    @Operation(summary = "Aceita o pedido e inicia o preparo",
            description = "CONFIRMADO para EM_PREPARO. Vale para todas as formas de pagamento.")
    @APIResponse(responseCode = "200", description = "Pedido em preparo.",
            content = @Content(schema = @Schema(implementation = PedidoResponse.class)))
    @APIResponse(responseCode = "404", description = "Pedido inexistente ou de outro restaurante.")
    @APIResponse(responseCode = "409", description = "O status atual não permite aceitar (transição inválida), ou o "
            + "pedido foi alterado por outra operação.")
    public PedidoResponse aceitar(@PathParam("codigo") UUID codigo) {
        return service.aceitar(dono(), codigo);
    }

    @POST
    @Path("/{codigo}/pronto")
    @Operation(summary = "Marca o pedido como pronto para retirada",
            description = "EM_PREPARO para PRONTO_PARA_RETIRADA; a partir daí o pedido aparece para os entregadores.")
    @APIResponse(responseCode = "200", description = "Pedido pronto para retirada.",
            content = @Content(schema = @Schema(implementation = PedidoResponse.class)))
    @APIResponse(responseCode = "404", description = "Pedido inexistente ou de outro restaurante.")
    @APIResponse(responseCode = "409", description = "O status atual não permite marcar como pronto (transição "
            + "inválida), ou o pedido foi alterado por outra operação.")
    public PedidoResponse pronto(@PathParam("codigo") UUID codigo) {
        return service.marcarPronto(dono(), codigo);
    }

    @POST
    @Path("/{codigo}/recusar")
    @Operation(summary = "Recusa o pedido",
            description = "Em CONFIRMADO ou EM_PREPARO. O motivo é obrigatório e fica visível ao cliente. Pagamento "
                    + "aprovado é estornado.")
    @APIResponse(responseCode = "200", description = "Pedido cancelado pelo restaurante.",
            content = @Content(schema = @Schema(implementation = PedidoResponse.class)))
    @APIResponse(responseCode = "404", description = "Pedido inexistente ou de outro restaurante.")
    @APIResponse(responseCode = "409", description = "O status atual não permite recusar (transição inválida), ou o "
            + "pedido foi alterado por outra operação.")
    public PedidoResponse recusar(@PathParam("codigo") UUID codigo,
            @NotNull(message = "Corpo da requisição é obrigatório") @Valid MotivoRequest request) {
        return service.recusar(dono(), codigo, request.motivo());
    }

    private UUID dono() {
        return UUID.fromString(jwt.getSubject());
    }
}
