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

@Path("/admin/pedidos")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("ADMIN")
public class AdminPedidoResource {

    private final PedidoService service;
    private final JsonWebToken jwt;

    public AdminPedidoResource(PedidoService service, JsonWebToken jwt) {
        this.service = service;
        this.jwt = jwt;
    }

    @GET
    public Pagina<PedidoResumoResponse> listar(
            @QueryParam("status") StatusPedido status,
            @QueryParam("page") @DefaultValue("0") @Min(0) int page,
            @QueryParam("size") @DefaultValue("20") @Min(1) @Max(Pagina.TAMANHO_MAXIMO) int size) {
        return service.listarParaAdmin(status, page, size);
    }

    @POST
    @Path("/{codigo}/cancelar")
    public PedidoResponse cancelar(@PathParam("codigo") UUID codigo,
            @NotNull(message = "Corpo da requisição é obrigatório") @Valid MotivoRequest request) {
        return service.cancelarComoAdmin(UUID.fromString(jwt.getSubject()), codigo, request.motivo());
    }
}
