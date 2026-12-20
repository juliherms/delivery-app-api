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
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;

@Path("/pedidos")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("CLIENTE")
public class PedidoResource {

    private final PedidoService service;
    private final JsonWebToken jwt;

    public PedidoResource(PedidoService service, JsonWebToken jwt) {
        this.service = service;
        this.jwt = jwt;
    }

    @POST
    public Response criar(@NotNull(message = "Corpo da requisição é obrigatório") @Valid CriarPedidoRequest request) {
        var pedido = service.criar(usuario(), request);
        return Response.created(URI.create("/pedidos/" + pedido.codigo())).entity(pedido).build();
    }

    @GET
    public Pagina<PedidoResumoResponse> listar(
            @QueryParam("status") StatusPedido status,
            @QueryParam("page") @DefaultValue("0") @Min(0) int page,
            @QueryParam("size") @DefaultValue("20") @Min(1) @Max(Pagina.TAMANHO_MAXIMO) int size) {
        return service.listarDoCliente(usuario(), status, page, size);
    }

    @GET
    @Path("/{codigo}")
    public PedidoResponse detalhe(@PathParam("codigo") UUID codigo) {
        return service.detalheDoCliente(usuario(), codigo);
    }

    @GET
    @Path("/{codigo}/status")
    public StatusPedidoResponse status(@PathParam("codigo") UUID codigo) {
        return service.statusDoCliente(usuario(), codigo);
    }

    @POST
    @Path("/{codigo}/cancelar")
    public PedidoResponse cancelar(@PathParam("codigo") UUID codigo,
            @NotNull(message = "Corpo da requisição é obrigatório") @Valid MotivoRequest request) {
        return service.cancelarComoCliente(usuario(), codigo, request.motivo());
    }

    private UUID usuario() {
        return UUID.fromString(jwt.getSubject());
    }
}
