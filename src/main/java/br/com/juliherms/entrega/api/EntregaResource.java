package br.com.juliherms.entrega.api;

import br.com.juliherms.entrega.application.EntregaService;
import br.com.juliherms.pedido.domain.StatusPedido;
import br.com.juliherms.shared.Pagina;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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

@Path("/entregas")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("ENTREGADOR")
public class EntregaResource {

    private final EntregaService service;
    private final JsonWebToken jwt;

    public EntregaResource(EntregaService service, JsonWebToken jwt) {
        this.service = service;
        this.jwt = jwt;
    }

    @GET
    @Path("/disponiveis")
    public Pagina<EntregaDisponivelResponse> disponiveis(
            @QueryParam("page") @DefaultValue("0") @Min(0) int page,
            @QueryParam("size") @DefaultValue("20") @Min(1) @Max(Pagina.TAMANHO_MAXIMO) int size) {
        return service.disponiveis(usuario(), page, size);
    }

    @GET
    @Path("/minhas")
    public Pagina<EntregaResponse> minhas(
            @QueryParam("status") StatusPedido status,
            @QueryParam("page") @DefaultValue("0") @Min(0) int page,
            @QueryParam("size") @DefaultValue("20") @Min(1) @Max(Pagina.TAMANHO_MAXIMO) int size) {
        return service.minhas(usuario(), status, page, size);
    }

    @GET
    @Path("/{codigo}")
    public EntregaResponse detalhe(@PathParam("codigo") UUID codigo) {
        return service.detalhe(usuario(), codigo);
    }

    @POST
    @Path("/{codigo}/aceitar")
    public EntregaResponse aceitar(@PathParam("codigo") UUID codigo) {
        return service.aceitar(usuario(), codigo);
    }

    @POST
    @Path("/{codigo}/retirar")
    public EntregaResponse retirar(@PathParam("codigo") UUID codigo) {
        return service.retirar(usuario(), codigo);
    }

    @POST
    @Path("/{codigo}/entregue")
    public EntregaResponse entregue(@PathParam("codigo") UUID codigo) {
        return service.entregar(usuario(), codigo);
    }

    /** O corpo é opcional: sem ele, a desistência fica sem motivo. */
    @POST
    @Path("/{codigo}/desistir")
    public EntregaResponse desistir(@PathParam("codigo") UUID codigo, @Valid DesistenciaRequest request) {
        return service.desistir(usuario(), codigo, request == null ? null : request.motivo());
    }

    private UUID usuario() {
        return UUID.fromString(jwt.getSubject());
    }
}
