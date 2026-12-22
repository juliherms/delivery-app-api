package br.com.juliherms.auth.api;

import br.com.juliherms.auth.application.AuthService;
import br.com.juliherms.auth.application.MfaService;
import br.com.juliherms.shared.ProblemDetails;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/auth")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@PermitAll
@Tag(name = "Autenticação", description = "Login e verificação em duas etapas (MFA por e-mail) do cliente. "
        + "Restaurante, entregador e administrador entram só com a senha.")
public class AuthResource {

    private final AuthService service;
    private final MfaService mfa;

    public AuthResource(AuthService service, MfaService mfa) {
        this.service = service;
        this.mfa = mfa;
    }

    @POST
    @Path("/login")
    @Operation(summary = "Autentica com e-mail e senha",
            description = "Restaurante, entregador e administrador recebem o JWT direto. O cliente recebe um desafio e um "
                    + "código de acesso por e-mail, a confirmar em /auth/mfa/verificar; essa resposta é a mesma com o e-mail "
                    + "verificado ou não.")
    @APIResponse(responseCode = "200", description = "Token (perfis sem MFA) ou desafio da MFA (cliente).",
            content = @Content(mediaType = MediaType.APPLICATION_JSON,
                    schema = @Schema(oneOf = {LoginResponse.class, DesafioResponse.class})))
    @APIResponse(responseCode = "401", description = "Credenciais inválidas (a mesma mensagem para senha errada, "
            + "usuário inexistente ou inativo).", content = @Content(mediaType = ProblemDetails.MEDIA_TYPE,
                    schema = @Schema(implementation = ProblemDetails.class)))
    @APIResponse(responseCode = "503", description = "Cliente: o e-mail com o código não pôde ser enviado; nenhum "
            + "desafio é criado e o cliente tenta de novo.")
    public RespostaLogin login(@NotNull(message = "Corpo da requisição é obrigatório") @Valid LoginRequest request) {
        return service.login(request.email(), request.senha());
    }

    @POST
    @Path("/mfa/verificar")
    @Operation(summary = "Conclui o login do cliente com o código de acesso",
            description = "O código vale uma vez e por tempo limitado; erros repetidos invalidam o desafio e o cliente refaz "
                    + "o login. O primeiro código aceito também verifica o e-mail.")
    @APIResponse(responseCode = "200", description = "Token JWT do cliente.")
    @APIResponse(responseCode = "401", description = "Código inválido ou expirado, desafio inexistente ou esgotado "
            + "(a mesma mensagem para todos os casos).", content = @Content(mediaType = ProblemDetails.MEDIA_TYPE,
                    schema = @Schema(implementation = ProblemDetails.class)))
    public LoginResponse verificar(
            @NotNull(message = "Corpo da requisição é obrigatório") @Valid VerificarMfaRequest request) {
        return mfa.verificar(request.desafio(), request.codigo());
    }

    @POST
    @Path("/mfa/reenviar")
    @Operation(summary = "Reenvia o código de acesso do desafio",
            description = "Gera e envia um novo código para o mesmo desafio; o anterior deixa de valer. Vale também para "
                    + "desafio expirado, mas não para desafio inexistente, concluído ou esgotado.")
    @APIResponse(responseCode = "200", description = "Mesmo desafio, com nova validade.")
    @APIResponse(responseCode = "401", description = "Desafio inexistente, concluído ou esgotado (mesma mensagem do verificar).",
            content = @Content(mediaType = ProblemDetails.MEDIA_TYPE, schema = @Schema(implementation = ProblemDetails.class)))
    @APIResponse(responseCode = "429", description = "Reenvio antes do intervalo mínimo desde o último envio.")
    @APIResponse(responseCode = "503", description = "O e-mail não pôde ser enviado; o código anterior continua valendo e "
            + "o intervalo não é consumido.")
    public DesafioResponse reenviar(
            @NotNull(message = "Corpo da requisição é obrigatório") @Valid ReenviarMfaRequest request) {
        return mfa.reenviar(request.desafio());
    }
}
