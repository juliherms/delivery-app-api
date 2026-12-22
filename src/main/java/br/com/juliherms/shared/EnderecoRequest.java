package br.com.juliherms.shared;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record EnderecoRequest(
        @Schema(examples = "Rua das Flores") @NotBlank @Size(max = 150) String logradouro,
        @Schema(examples = "123") @NotBlank @Size(max = 20) String numero,
        @Schema(examples = "Apto 45") @Size(max = 100) String complemento,
        @Schema(examples = "Centro") @NotBlank @Size(max = 100) String bairro,
        @Schema(examples = "São Paulo") @NotBlank @Size(max = 100) String cidade,
        @Schema(examples = "SP") @NotBlank @Pattern(regexp = "[A-Za-z]{2}", message = "UF deve ter 2 letras") String uf,
        @Schema(examples = "01001-000") @NotBlank @Pattern(regexp = "\\d{5}-?\\d{3}", message = "CEP inválido") String cep) {

    public Endereco paraEntidade() {
        return new Endereco(logradouro.trim(), numero.trim(), complemento == null ? null : complemento.trim(),
                bairro.trim(), cidade.trim(), uf.toUpperCase(), Documentos.somenteDigitos(cep));
    }
}
