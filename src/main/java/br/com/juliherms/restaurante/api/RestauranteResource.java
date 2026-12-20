package br.com.juliherms.restaurante.api;

import br.com.juliherms.restaurante.application.RestauranteService;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;

@Path("/restaurantes")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class RestauranteResource {

    private final RestauranteService service;

    public RestauranteResource(RestauranteService service) {
        this.service = service;
    }

    @POST
    @PermitAll
    public Response cadastrar(@Valid CadastrarRestauranteRequest request) {
        var restaurante = service.cadastrar(request);
        return Response.created(URI.create("/restaurantes/" + restaurante.getCodigo()))
                .entity(RestauranteResponse.de(restaurante)).build();
    }
}
