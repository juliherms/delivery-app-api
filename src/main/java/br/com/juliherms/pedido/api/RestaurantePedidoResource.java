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

@Path("/restaurantes/me/pedidos")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("RESTAURANTE")
public class RestaurantePedidoResource {

    private final PedidoService service;
    private final JsonWebToken jwt;

    public RestaurantePedidoResource(PedidoService service, JsonWebToken jwt) {
        this.service = service;
        this.jwt = jwt;
    }

    @GET
    public Pagina<PedidoResumoResponse> listar(
            @QueryParam("status") StatusPedido status,
            @QueryParam("page") @DefaultValue("0") @Min(0) int page,
            @QueryParam("size") @DefaultValue("20") @Min(1) @Max(Pagina.TAMANHO_MAXIMO) int size) {
        return service.listarDoRestaurante(dono(), status, page, size);
    }

    @GET
    @Path("/{codigo}")
    public PedidoResponse detalhe(@PathParam("codigo") UUID codigo) {
        return service.detalheDoRestaurante(dono(), codigo);
    }

    @POST
    @Path("/{codigo}/aceitar")
    public PedidoResponse aceitar(@PathParam("codigo") UUID codigo) {
        return service.aceitar(dono(), codigo);
    }

    @POST
    @Path("/{codigo}/pronto")
    public PedidoResponse pronto(@PathParam("codigo") UUID codigo) {
        return service.marcarPronto(dono(), codigo);
    }

    @POST
    @Path("/{codigo}/recusar")
    public PedidoResponse recusar(@PathParam("codigo") UUID codigo,
            @NotNull(message = "Corpo da requisição é obrigatório") @Valid MotivoRequest request) {
        return service.recusar(dono(), codigo, request.motivo());
    }

    private UUID dono() {
        return UUID.fromString(jwt.getSubject());
    }
}
