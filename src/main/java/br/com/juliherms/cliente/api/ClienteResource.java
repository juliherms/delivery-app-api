package br.com.juliherms.cliente.api;

import br.com.juliherms.cliente.application.ClienteService;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.UUID;
import org.eclipse.microprofile.jwt.JsonWebToken;

@Path("/clientes")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class ClienteResource {

    private final ClienteService service;
    private final JsonWebToken jwt;

    public ClienteResource(ClienteService service, JsonWebToken jwt) {
        this.service = service;
        this.jwt = jwt;
    }

    @POST
    @PermitAll
    public Response cadastrar(@NotNull(message = "Corpo da requisição é obrigatório") @Valid CadastrarClienteRequest request) {
        var cliente = service.cadastrar(request);
        return Response.created(URI.create("/clientes/me")).entity(ClienteResponse.de(cliente)).build();
    }

    @GET
    @Path("/me")
    @RolesAllowed("CLIENTE")
    public ClienteResponse me() {
        return ClienteResponse.de(service.buscarPorUsuario(UUID.fromString(jwt.getSubject())));
    }

    @PUT
    @Path("/me")
    @RolesAllowed("CLIENTE")
    public ClienteResponse atualizar(@NotNull(message = "Corpo da requisição é obrigatório") @Valid AtualizarClienteRequest request) {
        return ClienteResponse.de(service.atualizar(UUID.fromString(jwt.getSubject()), request));
    }
}
