package br.com.juliherms.auth.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

public record VerificarMfaRequest(
        @NotNull UUID desafio,
        @NotNull @Pattern(regexp = "\\d{6}", message = "Deve ter exatamente 6 dígitos") String codigo) {

    /** Nunca expõe o código de acesso em logs ou mensagens de erro. */
    @Override
    public String toString() {
        return "VerificarMfaRequest[desafio=" + desafio + ", codigo=***]";
    }
}
