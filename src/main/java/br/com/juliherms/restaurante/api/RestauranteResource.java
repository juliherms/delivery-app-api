package br.com.juliherms.restaurante.api;

import br.com.juliherms.restaurante.application.CardapioService;
import br.com.juliherms.restaurante.application.RestauranteService;
import br.com.juliherms.shared.Pagina;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PATCH;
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

@Path("/restaurantes")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class RestauranteResource {

    private final RestauranteService service;
    private final CardapioService cardapio;
    private final JsonWebToken jwt;

    public RestauranteResource(RestauranteService service, CardapioService cardapio, JsonWebToken jwt) {
        this.service = service;
        this.cardapio = cardapio;
        this.jwt = jwt;
    }

    @POST
    @PermitAll
    public Response cadastrar(@NotNull(message = "Corpo da requisição é obrigatório") @Valid CadastrarRestauranteRequest request) {
        var restaurante = service.cadastrar(request);
        return Response.created(URI.create("/restaurantes/" + restaurante.getCodigo()))
                .entity(RestauranteResponse.de(restaurante)).build();
    }

    @GET
    @PermitAll
    public Pagina<RestauranteResumoResponse> listar(
            @QueryParam("nome") String nome,
            @QueryParam("cidade") String cidade,
            @QueryParam("page") @DefaultValue("0") @Min(0) int page,
            @QueryParam("size") @DefaultValue("20") @Min(1) @Max(Pagina.TAMANHO_MAXIMO) int size) {
        return service.pesquisarAtivos(nome, cidade, page, size).mapear(RestauranteResumoResponse::de);
    }

    @GET
    @Path("/{codigo}/cardapio")
    @PermitAll
    public CardapioResponse cardapio(@PathParam("codigo") UUID codigo) {
        return cardapio.cardapio(codigo);
    }

    @GET
    @Path("/me")
    @RolesAllowed("RESTAURANTE")
    public RestauranteResponse me() {
        return RestauranteResponse.de(service.buscarDoDono(dono()));
    }

    @PATCH
    @Path("/me/abertura")
    @RolesAllowed("RESTAURANTE")
    public RestauranteResponse abertura(@NotNull(message = "Corpo da requisição é obrigatório") @Valid AberturaRequest request) {
        return RestauranteResponse.de(service.alterarAbertura(dono(), request.aberto()));
    }

    private UUID dono() {
        return UUID.fromString(jwt.getSubject());
    }
}
