package br.com.juliherms.shared;

import io.quarkus.hibernate.validator.runtime.jaxrs.ResteasyReactiveViolationException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Path;
import java.util.Comparator;
import java.util.List;
import org.jboss.resteasy.reactive.RestResponse;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

public class TratamentoErros {

    static final String PROBLEM_JSON = "application/problem+json";

    @ServerExceptionMapper
    public RestResponse<ProblemDetails> negocio(NegocioException e) {
        var corpo = new ProblemDetails("about:blank", e.getTitulo(), e.getStatus(), e.getMessage(), null);
        return resposta(e.getStatus(), corpo);
    }

    @ServerExceptionMapper
    public RestResponse<ProblemDetails> validacao(ResteasyReactiveViolationException e) {
        List<ProblemDetails.Erro> erros = e.getConstraintViolations().stream()
                .map(v -> new ProblemDetails.Erro(campo(v), v.getMessage()))
                .sorted(Comparator.comparing(ProblemDetails.Erro::campo).thenComparing(ProblemDetails.Erro::mensagem))
                .toList();
        var corpo = new ProblemDetails("about:blank", "Dados inválidos", 400,
                "Um ou mais campos são inválidos.", erros);
        return resposta(400, corpo);
    }

    private static RestResponse<ProblemDetails> resposta(int status, ProblemDetails corpo) {
        return RestResponse.ResponseBuilder.<ProblemDetails>create(status).entity(corpo).type(PROBLEM_JSON).build();
    }

    /** Monta o caminho do campo ignorando os nós de método e de parâmetro (ex.: "endereco.cep"). */
    private static String campo(ConstraintViolation<?> v) {
        StringBuilder sb = new StringBuilder();
        for (Path.Node no : v.getPropertyPath()) {
            if (no.getKind() == jakarta.validation.ElementKind.PROPERTY && no.getName() != null) {
                if (!sb.isEmpty()) {
                    sb.append('.');
                }
                sb.append(no.getName());
            }
        }
        return sb.isEmpty() ? "corpo" : sb.toString();
    }
}
