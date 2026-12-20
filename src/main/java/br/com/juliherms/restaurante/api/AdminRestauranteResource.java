package br.com.juliherms.restaurante.api;

import br.com.juliherms.restaurante.application.RestauranteService;
import br.com.juliherms.shared.Pagina;
import br.com.juliherms.shared.StatusAprovacao;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.util.UUID;

@Path("/admin/restaurantes")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("ADMIN")
public class AdminRestauranteResource {

    private final RestauranteService service;

    public AdminRestauranteResource(RestauranteService service) {
        this.service = service;
    }

    @GET
    public Pagina<RestauranteResponse> listar(
            @QueryParam("status") StatusAprovacao status,
            @QueryParam("page") @DefaultValue("0") @Min(0) int page,
            @QueryParam("size") @DefaultValue("20") @Min(1) @Max(Pagina.TAMANHO_MAXIMO) int size) {
        return service.listarParaAdmin(status, page, size).mapear(RestauranteResponse::de);
    }

    @PATCH
    @Path("/{codigo}/status")
    public RestauranteResponse alterarStatus(@PathParam("codigo") UUID codigo, @NotNull(message = "Corpo da requisição é obrigatório") @Valid StatusRequest request) {
        return RestauranteResponse.de(service.alterarStatus(codigo, request.status()));
    }
}
