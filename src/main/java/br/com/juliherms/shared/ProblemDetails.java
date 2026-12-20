package br.com.juliherms.shared;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProblemDetails(String type, String title, int status, String detail, List<Erro> errors) {

    public record Erro(String campo, String mensagem) {
    }
}
