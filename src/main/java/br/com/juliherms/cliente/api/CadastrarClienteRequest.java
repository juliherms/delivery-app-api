package br.com.juliherms.cliente.api;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
import br.com.juliherms.shared.Cpf;
import br.com.juliherms.shared.EnderecoRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CadastrarClienteRequest(
        @Schema(examples = "Maria da Silva") @NotBlank @Size(max = 120) String nome,
        @Schema(examples = "maria.silva@exemplo.com") @NotBlank @Email @Size(max = 180) String email,
        @Schema(examples = "senhaSegura123", description = "De 8 a 72 caracteres; guardada só como hash.")
        @NotBlank @Size(min = 8, max = 72, message = "Senha deve ter entre 8 e 72 caracteres") String senha,
        @Schema(examples = "529.982.247-25", description = "CPF válido (dígitos verificadores), com ou sem máscara.")
        @NotBlank @Cpf String cpf,
        @Schema(examples = "(11) 90000-0000") @NotBlank @Size(max = 20) String telefone,
        @NotNull @Valid EnderecoRequest endereco) {

    /** Nunca expõe a senha em logs ou mensagens de erro. */
    @Override
    public String toString() {
        return "CadastrarClienteRequest[senha=***]";
    }
}
