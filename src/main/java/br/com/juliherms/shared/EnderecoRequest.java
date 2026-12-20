package br.com.juliherms.shared;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record EnderecoRequest(
        @NotBlank @Size(max = 150) String logradouro,
        @NotBlank @Size(max = 20) String numero,
        @Size(max = 100) String complemento,
        @NotBlank @Size(max = 100) String bairro,
        @NotBlank @Size(max = 100) String cidade,
        @NotBlank @Pattern(regexp = "[A-Za-z]{2}", message = "UF deve ter 2 letras") String uf,
        @NotBlank @Pattern(regexp = "\\d{5}-?\\d{3}", message = "CEP inválido") String cep) {

    public Endereco paraEntidade() {
        return new Endereco(logradouro.trim(), numero.trim(), complemento == null ? null : complemento.trim(),
                bairro.trim(), cidade.trim(), uf.toUpperCase(), Documentos.somenteDigitos(cep));
    }
}
