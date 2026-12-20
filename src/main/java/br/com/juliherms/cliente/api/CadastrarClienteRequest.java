package br.com.juliherms.cliente.api;

import br.com.juliherms.shared.Cpf;
import br.com.juliherms.shared.EnderecoRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CadastrarClienteRequest(
        @NotBlank @Size(max = 120) String nome,
        @NotBlank @Email @Size(max = 180) String email,
        @NotBlank @Size(min = 8, max = 72, message = "Senha deve ter entre 8 e 72 caracteres") String senha,
        @NotBlank @Cpf String cpf,
        @NotBlank @Size(max = 20) String telefone,
        @NotNull @Valid EnderecoRequest endereco) {

    /** Nunca expõe a senha em logs ou mensagens de erro. */
    @Override
    public String toString() {
        return "CadastrarClienteRequest[senha=***]";
    }
}
