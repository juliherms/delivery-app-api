package br.com.juliherms.shared;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.media.Schema;

@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(name = "ProblemDetails", description = "Erro no formato Problem Details (RFC 7807), com Content-Type application/problem+json.")
public record ProblemDetails(
        @Schema(description = "Identificador do tipo do erro.", examples = "about:blank") String type,
        @Schema(description = "Resumo curto do erro.", examples = "Dados inválidos") String title,
        @Schema(description = "Código HTTP da resposta.", examples = "400") int status,
        @Schema(description = "Explicação do erro, quando há.", examples = "Um ou mais campos são inválidos.") String detail,
        @Schema(description = "Erros por campo; em falha de validação e no 409 de e-mail, CPF ou CNPJ já cadastrado.") List<Erro> errors) {

    /** Tipo de mídia do erro: usado pelo tratamento de erros e pela documentação OpenAPI. */
    public static final String MEDIA_TYPE = "application/problem+json";

    @Schema(name = "ErroDeCampo", description = "Campo inválido e o motivo.")
    public record Erro(
            @Schema(description = "Caminho do campo no corpo ou o nome do parâmetro.", examples = "endereco.cep") String campo,
            @Schema(description = "Motivo da rejeição.", examples = "Deve ter 8 dígitos") String mensagem) {
    }
}
