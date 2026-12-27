package br.com.juliherms.cliente.api;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.headers.Header;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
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
@Tag(name = "Clientes", description = "Cadastro do cliente e seus dados. O login do cliente tem duas etapas (ver Autenticação).")
public class ClienteResource {

    private final ClienteService service;
    private final JsonWebToken jwt;

    public ClienteResource(ClienteService service, JsonWebToken jwt) {
        this.service = service;
        this.jwt = jwt;
    }

    @POST
    @PermitAll
    @Operation(summary = "Cadastra um cliente",
            description = "Cria o usuário (perfil CLIENTE) e o cliente, com o e-mail ainda não verificado. Não envia código "
                    + "nem devolve token: o primeiro login, com o código de acesso da MFA, verifica o e-mail.")
    @APIResponse(responseCode = "201", description = "Cliente criado.", headers = @Header(name = "Location", description = "Caminho do recurso criado.", schema = @Schema(type = SchemaType.STRING)),
            content = @Content(schema = @Schema(implementation = ClienteResponse.class)))
    @APIResponse(responseCode = "409", description = "E-mail ou CPF já cadastrado; errors[] diz qual campo "
            + "(os dois, se ambos já existem).")
    public Response cadastrar(@NotNull(message = "Corpo da requisição é obrigatório") @Valid CadastrarClienteRequest request) {
        var cliente = service.cadastrar(request);
        return Response.created(URI.create("/clientes/me")).entity(ClienteResponse.de(cliente)).build();
    }

    @GET
    @Path("/me")
    @RolesAllowed("CLIENTE")
    @Operation(summary = "Consulta os dados do cliente autenticado")
    public ClienteResponse me() {
        return ClienteResponse.de(service.buscarPorUsuario(UUID.fromString(jwt.getSubject())));
    }

    @PUT
    @Path("/me")
    @RolesAllowed("CLIENTE")
    @Operation(summary = "Atualiza nome e telefone do cliente autenticado")
    public ClienteResponse atualizar(@NotNull(message = "Corpo da requisição é obrigatório") @Valid AtualizarClienteRequest request) {
        return ClienteResponse.de(service.atualizar(UUID.fromString(jwt.getSubject()), request));
    }
}
