package br.com.juliherms.shared;

import io.quarkus.hibernate.validator.runtime.jaxrs.ResteasyReactiveViolationException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Path;
import java.util.Comparator;
import java.util.List;
import org.jboss.resteasy.reactive.RestResponse;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

public class TratamentoErros {

    static final String PROBLEM_JSON = ProblemDetails.MEDIA_TYPE;

    @ServerExceptionMapper
    public RestResponse<ProblemDetails> negocio(NegocioException e) {
        var corpo = new ProblemDetails("about:blank", e.getTitulo(), e.getStatus(), e.getMessage(), e.getErros());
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

    /** Tipo errado ou enum inválido. Prioridade alta para substituir o mapper embutido do Quarkus, que expõe atributos internos. */
    @ServerExceptionMapper(priority = 1000)
    public RestResponse<ProblemDetails> tipoInvalido(tools.jackson.databind.exc.MismatchedInputException e) {
        return corpoInvalido();
    }

    @ServerExceptionMapper
    public RestResponse<ProblemDetails> jackson(tools.jackson.core.JacksonException e) {
        return corpoInvalido();
    }

    /** Erros HTTP do JAX-RS (JSON malformado, 404 de path param, 415...) também saem como Problem Details. */
    @ServerExceptionMapper
    public RestResponse<ProblemDetails> http(jakarta.ws.rs.WebApplicationException e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof tools.jackson.core.JacksonException) {
                return corpoInvalido();
            }
        }
        int status = e.getResponse().getStatus();
        var razao = jakarta.ws.rs.core.Response.Status.fromStatusCode(status);
        String titulo = razao != null ? razao.getReasonPhrase() : "Erro";
        return resposta(status, new ProblemDetails("about:blank", titulo, status, null, null));
    }

    private static RestResponse<ProblemDetails> corpoInvalido() {
        var corpo = new ProblemDetails("about:blank", "Corpo da requisição inválido", 400,
                "O corpo da requisição não é um JSON válido para esta operação.", null);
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
        if (sb.isEmpty()) {
            // Violação em parâmetro de query/path (ex.: size > 100): usa o nome do parâmetro.
            for (Path.Node no : v.getPropertyPath()) {
                if (no.getKind() == jakarta.validation.ElementKind.PARAMETER && no.getName() != null) {
                    sb.setLength(0);
                    // O parâmetro do corpo da requisição se chama "request" nos resources.
                    sb.append("request".equals(no.getName()) ? "corpo" : no.getName());
                }
            }
        }
        return sb.isEmpty() ? "corpo" : sb.toString();
    }
}
