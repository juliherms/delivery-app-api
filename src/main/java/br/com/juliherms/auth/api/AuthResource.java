package br.com.juliherms.auth.api;

import br.com.juliherms.auth.application.AuthService;
import br.com.juliherms.auth.application.MfaService;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

@Path("/auth")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@PermitAll
public class AuthResource {

    private final AuthService service;
    private final MfaService mfa;

    public AuthResource(AuthService service, MfaService mfa) {
        this.service = service;
        this.mfa = mfa;
    }

    @POST
    @Path("/login")
    public RespostaLogin login(@NotNull(message = "Corpo da requisição é obrigatório") @Valid LoginRequest request) {
        return service.login(request.email(), request.senha());
    }

    @POST
    @Path("/mfa/verificar")
    public LoginResponse verificar(
            @NotNull(message = "Corpo da requisição é obrigatório") @Valid VerificarMfaRequest request) {
        return mfa.verificar(request.desafio(), request.codigo());
    }

    @POST
    @Path("/mfa/reenviar")
    public DesafioResponse reenviar(
            @NotNull(message = "Corpo da requisição é obrigatório") @Valid ReenviarMfaRequest request) {
        return mfa.reenviar(request.desafio());
    }
}
