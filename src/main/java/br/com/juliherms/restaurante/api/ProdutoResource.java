package br.com.juliherms.restaurante.api;

import br.com.juliherms.restaurante.application.CardapioService;
import br.com.juliherms.shared.Pagina;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;

@Path("/restaurantes/me/produtos")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("RESTAURANTE")
public class ProdutoResource {

    private final CardapioService service;
    private final JsonWebToken jwt;

    public ProdutoResource(CardapioService service, JsonWebToken jwt) {
        this.service = service;
        this.jwt = jwt;
    }

    @POST
    public Response criar(@NotNull(message = "Corpo da requisição é obrigatório") @Valid ProdutoRequest request) {
        var produto = service.criarProduto(dono(), request);
        return Response.created(URI.create("/restaurantes/me/produtos/" + produto.getCodigo()))
                .entity(ProdutoResponse.de(produto)).build();
    }

    /** Lista todos os produtos do dono, inclusive os indisponíveis. */
    @GET
    public Pagina<ProdutoResponse> listar(
            @QueryParam("categoria") UUID categoria,
            @QueryParam("page") @DefaultValue("0") @Min(0) int page,
            @QueryParam("size") @DefaultValue("20") @Min(1) @Max(Pagina.TAMANHO_MAXIMO) int size) {
        return service.listarProdutos(dono(), categoria, page, size).mapear(ProdutoResponse::de);
    }

    @PUT
    @Path("/{codigo}")
    public ProdutoResponse atualizar(@PathParam("codigo") UUID codigo, @NotNull(message = "Corpo da requisição é obrigatório") @Valid ProdutoRequest request) {
        return ProdutoResponse.de(service.atualizarProduto(dono(), codigo, request));
    }

    @DELETE
    @Path("/{codigo}")
    public void apagar(@PathParam("codigo") UUID codigo) {
        service.apagarProduto(dono(), codigo);
    }

    private UUID dono() {
        return UUID.fromString(jwt.getSubject());
    }
}
