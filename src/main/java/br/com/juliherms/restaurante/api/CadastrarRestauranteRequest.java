package br.com.juliherms.restaurante.api;

import br.com.juliherms.shared.Cnpj;
import br.com.juliherms.shared.EnderecoRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record CadastrarRestauranteRequest(
        @NotBlank @Size(max = 120) String nomeResponsavel,
        @NotBlank @Email @Size(max = 180) String email,
        @NotBlank @Size(min = 8, max = 72, message = "Senha deve ter entre 8 e 72 caracteres") String senha,
        @NotBlank @Size(max = 120) String nomeRestaurante,
        @NotBlank @Cnpj String cnpj,
        @NotNull @Valid EnderecoRequest endereco,
        @NotNull @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal taxaEntrega) {

    /** Nunca expõe a senha em logs ou mensagens de erro. */
    @Override
    public String toString() {
        return "CadastrarRestauranteRequest[senha=***]";
    }
}
