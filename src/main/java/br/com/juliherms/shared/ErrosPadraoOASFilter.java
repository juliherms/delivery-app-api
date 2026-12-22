package br.com.juliherms.shared;

import java.util.List;
import org.eclipse.microprofile.openapi.OASFactory;
import org.eclipse.microprofile.openapi.OASFilter;
import org.eclipse.microprofile.openapi.models.OpenAPI;
import org.eclipse.microprofile.openapi.models.Operation;
import org.eclipse.microprofile.openapi.models.PathItem;
import org.eclipse.microprofile.openapi.models.media.Schema;
import org.eclipse.microprofile.openapi.models.parameters.Parameter;

/**
 * Acrescenta ao contrato os erros que dependem só da estrutura do endpoint, para não repetir anotação em cada um:
 * <ul>
 *   <li>{@code 400} (Problem Details): há corpo, ou há parâmetro de query com restrição (ex.: {@code page >= 0});</li>
 *   <li>{@code 401} e {@code 403}: o endpoint é protegido. Vêm da camada de segurança do Quarkus e a API os
 *       devolve <b>sem corpo</b>; por isso são documentados sem corpo, e o teste do contrato os compara com a
 *       resposta real;</li>
 *   <li>{@code 404} (Problem Details): há parâmetro de caminho, ou parâmetro de query de enum (valor inválido
 *       resulta em 404 neste framework).</li>
 * </ul>
 * Respostas já declaradas à mão são mantidas; só se completa o corpo (Problem Details) de um 400, 404, 409, 422, 429
 * ou 503 declarado sem corpo. Os erros de regra (409, 422, 429, 503) não são criados aqui: são anotados à mão, só nos
 * endpoints que os devolvem. Um 401/403 que a API devolve com corpo (como o do login) leva o corpo na própria anotação.
 */
public class ErrosPadraoOASFilter implements OASFilter {

    private static final String REF_PROBLEMA = "#/components/schemas/ProblemDetails";
    private static final List<String> CODIGOS_COM_PROBLEMA = List.of("400", "404", "409", "422", "429", "503");

    @Override
    public void filterOpenAPI(OpenAPI openAPI) {
        if (openAPI.getPaths() == null || openAPI.getPaths().getPathItems() == null) {
            return;
        }
        for (PathItem item : openAPI.getPaths().getPathItems().values()) {
            item.getOperations().values().forEach(op -> completar(openAPI, op));
        }
    }

    private void completar(OpenAPI doc, Operation op) {
        if (op.getRequestBody() != null || temParametroValidado(op)) {
            comProblema(op, "400", "Requisição inválida: corpo ou parâmetro fora do formato esperado.");
        }
        if (op.getSecurity() != null && !op.getSecurity().isEmpty()) {
            semCorpo(op, "401", "Não autenticado: token ausente, inválido ou expirado. Sem corpo.");
            semCorpo(op, "403", "Sem permissão: o perfil do token não pode chamar este endpoint. Sem corpo.");
        }
        if (temParametroDeCaminho(op) || temParametroDeEnum(doc, op)) {
            comProblema(op, "404", "Recurso não encontrado, ou identificador/valor em formato inválido.");
        }
        for (String codigo : CODIGOS_COM_PROBLEMA) {
            var declarada = op.getResponses().getAPIResponse(codigo);
            if (declarada != null && declarada.getContent() == null) {
                declarada.content(corpoProblema());
            }
        }
    }

    private static List<Parameter> parametros(Operation op) {
        return op.getParameters() == null ? List.of() : op.getParameters();
    }

    private static boolean temParametroDeCaminho(Operation op) {
        return parametros(op).stream().anyMatch(p -> p.getIn() == Parameter.In.PATH);
    }

    private static boolean temParametroValidado(Operation op) {
        return parametros(op).stream().filter(p -> p.getIn() == Parameter.In.QUERY).anyMatch(p -> {
            Schema s = p.getSchema();
            return s != null && (s.getMinimum() != null || s.getMaximum() != null || s.getMinLength() != null
                    || s.getMaxLength() != null || s.getPattern() != null);
        });
    }

    private static boolean temParametroDeEnum(OpenAPI doc, Operation op) {
        return parametros(op).stream().filter(p -> p.getIn() == Parameter.In.QUERY).anyMatch(p -> {
            Schema s = p.getSchema();
            if (s == null) {
                return false;
            }
            if (s.getEnumeration() != null && !s.getEnumeration().isEmpty()) {
                return true;
            }
            String ref = s.getRef();
            if (ref == null || doc.getComponents() == null || doc.getComponents().getSchemas() == null) {
                return false;
            }
            Schema alvo = doc.getComponents().getSchemas().get(ref.substring(ref.lastIndexOf('/') + 1));
            return alvo != null && alvo.getEnumeration() != null && !alvo.getEnumeration().isEmpty();
        });
    }

    private static void comProblema(Operation op, String codigo, String descricao) {
        var existente = op.getResponses() == null ? null : op.getResponses().getAPIResponse(codigo);
        if (existente == null) {
            op.getResponses().addAPIResponse(codigo, OASFactory.createAPIResponse().description(descricao).content(corpoProblema()));
        } else if (existente.getContent() == null) {
            existente.content(corpoProblema());
        }
    }

    /** Cria a resposta sem corpo; a automática do Quarkus (descrição em inglês) também ganha o texto em português. */
    private static void semCorpo(Operation op, String codigo, String descricao) {
        var existente = op.getResponses().getAPIResponse(codigo);
        if (existente == null) {
            op.getResponses().addAPIResponse(codigo, OASFactory.createAPIResponse().description(descricao));
        } else if (existente.getContent() == null) {
            existente.description(descricao);
        }
    }

    private static org.eclipse.microprofile.openapi.models.media.Content corpoProblema() {
        return OASFactory.createContent().addMediaType(ProblemDetails.MEDIA_TYPE,
                OASFactory.createMediaType().schema(OASFactory.createSchema().ref(REF_PROBLEMA)));
    }
}
