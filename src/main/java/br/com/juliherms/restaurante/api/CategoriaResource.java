package br.com.juliherms.restaurante.api;

import br.com.juliherms.restaurante.application.CardapioService;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;

@Path("/restaurantes/me/categorias")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("RESTAURANTE")
public class CategoriaResource {

    private final CardapioService service;
    private final JsonWebToken jwt;

    public CategoriaResource(CardapioService service, JsonWebToken jwt) {
        this.service = service;
        this.jwt = jwt;
    }

    @POST
    public Response criar(@NotNull(message = "Corpo da requisição é obrigatório") @Valid CategoriaRequest request) {
        var categoria = service.criarCategoria(dono(), request);
        return Response.created(URI.create("/restaurantes/me/categorias/" + categoria.getCodigo()))
                .entity(CategoriaResponse.de(categoria)).build();
    }

    @GET
    public List<CategoriaResponse> listar() {
        return service.listarCategorias(dono()).stream().map(CategoriaResponse::de).toList();
    }

    @PUT
    @Path("/{codigo}")
    public CategoriaResponse atualizar(@PathParam("codigo") UUID codigo, @NotNull(message = "Corpo da requisição é obrigatório") @Valid CategoriaRequest request) {
        return CategoriaResponse.de(service.atualizarCategoria(dono(), codigo, request));
    }

    @DELETE
    @Path("/{codigo}")
    public void apagar(@PathParam("codigo") UUID codigo) {
        service.apagarCategoria(dono(), codigo);
    }

    private UUID dono() {
        return UUID.fromString(jwt.getSubject());
    }
}
