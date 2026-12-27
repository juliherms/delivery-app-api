package br.com.juliherms.restaurante.api;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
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
        @Schema(examples = "João Pereira") @NotBlank @Size(max = 120) String nomeResponsavel,
        @Schema(examples = "joao.pereira@exemplo.com") @NotBlank @Email @Size(max = 180) String email,
        @Schema(examples = "senhaSegura123", description = "De 8 a 72 caracteres; guardada só como hash.")
        @NotBlank @Size(min = 8, max = 72, message = "Senha deve ter entre 8 e 72 caracteres") String senha,
        @Schema(examples = "Pizzaria Bella Massa") @NotBlank @Size(max = 120) String nomeRestaurante,
        @Schema(examples = "11.222.333/0001-81", description = "CNPJ numérico ou alfanumérico: 12 letras ou dígitos e 2 dígitos verificadores, "
                + "com ou sem máscara (. / -); outros caracteres são rejeitados. Gravado em maiúsculas, sem máscara.")
        @NotBlank @Cnpj String cnpj,
        @NotNull @Valid EnderecoRequest endereco,
        @Schema(examples = "7.50", description = "Taxa de entrega fixa, em reais.")
        @NotNull @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal taxaEntrega) {

    /** Nunca expõe a senha em logs ou mensagens de erro. */
    @Override
    public String toString() {
        return "CadastrarRestauranteRequest[senha=***]";
    }
}
