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

@Path("/admin/pedidos")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("ADMIN")
@Tag(name = "Admin (pedidos)", description = "O ADMIN acompanha todos os pedidos e cancela qualquer um que ainda não tenha sido entregue.")
public class AdminPedidoResource {

    private final PedidoService service;
    private final JsonWebToken jwt;

    public AdminPedidoResource(PedidoService service, JsonWebToken jwt) {
        this.service = service;
        this.jwt = jwt;
    }

    @GET
    @Operation(summary = "Lista todos os pedidos da plataforma", description = "Paginada, do pedido mais novo para o mais antigo.")
    public Pagina<PedidoResumoResponse> listar(
            @Parameter(description = "Filtra pelo status do pedido.") @QueryParam("status") StatusPedido status,
            @Parameter(description = "Página, a partir de 0.") @QueryParam("page") @DefaultValue("0") @Min(0) int page,
            @Parameter(description = "Itens por página (de 1 a 100).") @QueryParam("size") @DefaultValue("20") @Min(1) @Max(Pagina.TAMANHO_MAXIMO) int size) {
        return service.listarParaAdmin(status, page, size);
    }

    @POST
    @Path("/{codigo}/cancelar")
    @Operation(summary = "Cancela um pedido", description = "Qualquer pedido que não esteja ENTREGUE nem CANCELADO. O motivo é obrigatório e fica visível no histórico. Pagamento aprovado é estornado.")
    @APIResponse(responseCode = "200", description = "Pedido cancelado.", content = @Content(schema = @Schema(implementation = PedidoResponse.class)))
    @APIResponse(responseCode = "404", description = "Pedido inexistente.")
    @APIResponse(responseCode = "409", description = "O pedido já foi entregue ou cancelado, ou foi alterado por outra operação.")
    public PedidoResponse cancelar(@PathParam("codigo") UUID codigo,
            @NotNull(message = "Corpo da requisição é obrigatório") @Valid MotivoRequest request) {
        return service.cancelarComoAdmin(UUID.fromString(jwt.getSubject()), codigo, request.motivo());
    }
}
