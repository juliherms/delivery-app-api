package br.com.juliherms.entrega.api;

import br.com.juliherms.shared.Cpf;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CadastrarEntregadorRequest(
        @NotBlank @Size(max = 120) String nome,
        @NotBlank @Email @Size(max = 180) String email,
        @NotBlank @Size(min = 8, max = 72, message = "Senha deve ter entre 8 e 72 caracteres") String senha,
        @NotBlank @Cpf String cpf,
        @NotBlank @Size(max = 60) String veiculo) {

    /** Nunca expõe a senha em logs ou mensagens de erro. */
    @Override
    public String toString() {
        return "CadastrarEntregadorRequest[senha=***]";
    }
}
