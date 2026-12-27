package br.com.juliherms.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** O guarda do contrato precisa falhar quando deve, apontando o endpoint: testado com documentos sintéticos. */
class ContratoOpenApiGuardaTest {

    private static final String PROBLEMA = """
            {"description":"erro","content":{"application/problem+json":{"schema":{"$ref":"#/components/schemas/ProblemDetails"}}}}""";

    private static Map<String, Object> doc(String paths, String schemas) {
        String json = "{\"openapi\":\"3.1.0\",\"paths\":" + paths + ",\"components\":{\"schemas\":" + schemas + "}}";
        return JsonMapper.builder().build().readValue(json, new TypeReference<Map<String, Object>>() {
        });
    }

    private static String operacao(String resumo, String tags, String security, String respostas) {
        return "{" + (resumo == null ? "" : "\"summary\":\"" + resumo + "\",") + (tags == null ? "" : "\"tags\":" + tags + ",")
                + (security == null ? "" : "\"security\":" + security + ",") + "\"responses\":" + respostas + "}";
    }

    private static final String SEM_SCHEMAS = "{\"ProblemDetails\":{\"type\":\"object\"}}";

    @Test
    void deveAceitarDocumentoCompletoEConsistenteComOCodigo() {
        var d = doc("{\"/api/v1/auth/login\":{\"post\":" + operacao("Autentica", "[\"Autenticação\"]", null,
                "{\"200\":{\"description\":\"ok\"},\"400\":" + PROBLEMA + "}") + "}}", SEM_SCHEMAS);

        assertEquals(List.of(), ContratoOpenApi.violacoes(d, List.of(), Set.of("POST /api/v1/auth/login")));
    }

    @Test
    void deveApontarOMetodoEOCaminhoDaOperacaoSemResumoESemTag() {
        var d = doc("{\"/api/v1/pedidos\":{\"post\":" + operacao(null, null, null, "{\"201\":{\"description\":\"ok\"}}") + "}}", SEM_SCHEMAS);

        var v = ContratoOpenApi.violacoes(d, List.of(), Set.of("POST /api/v1/pedidos"));

        assertEquals(List.of("POST /api/v1/pedidos: sem resumo (summary)", "POST /api/v1/pedidos: sem tag"), v);
    }

    @Test
    void deveIsentarDeResumoETagSoOsDominiosPendentesSemIsentarOsDemais() {
        var d = doc("{\"/api/v1/pedidos\":{\"post\":" + operacao(null, null, null, "{\"201\":{\"description\":\"ok\"}}") + "},"
                + "\"/api/v1/pedidosx\":{\"get\":" + operacao(null, null, null, "{\"200\":{\"description\":\"ok\"}}") + "}}", SEM_SCHEMAS);

        var v = ContratoOpenApi.violacoes(d, List.of("/api/v1/pedidos"), Set.of("POST /api/v1/pedidos", "GET /api/v1/pedidosx"));

        // "/pedidosx" não é filho de "/pedidos": o prefixo casa por segmento inteiro.
        assertEquals(List.of("GET /api/v1/pedidosx: sem resumo (summary)", "GET /api/v1/pedidosx: sem tag"), v);
    }

    @Test
    void deveExigir401E403NoEndpointProtegidoMesmoNoDominioPendente() {
        var d = doc("{\"/api/v1/admin/pedidos\":{\"get\":" + operacao(null, null, "[{\"bearerAuth\":[\"ADMIN\"]}]",
                "{\"200\":{\"description\":\"ok\"},\"401\":{\"description\":\"x\"}}") + "}}", SEM_SCHEMAS);

        var v = ContratoOpenApi.violacoes(d, List.of("/api/v1/admin"), Set.of("GET /api/v1/admin/pedidos"));

        assertEquals(List.of("GET /api/v1/admin/pedidos: endpoint protegido sem resposta 403"), v);
    }

    @Test
    void deveApontarOperacaoQueExisteSoNoCodigoOuSoNoDocumento() {
        var d = doc("{\"/api/v1/antigo\":{\"get\":" + operacao("Antigo", "[\"X\"]", null, "{\"200\":{\"description\":\"ok\"}}") + "}}", SEM_SCHEMAS);

        var v = ContratoOpenApi.violacoes(d, List.of(), Set.of("GET /api/v1/novo"));

        assertEquals(List.of("GET /api/v1/novo: existe no código e não está no documento",
                "GET /api/v1/antigo: está no documento e não existe no código"), v);
    }

    @Test
    void deveExigirProblemDetailsNosErrosDeEntradaERegra() {
        var d = doc("{\"/api/v1/x\":{\"post\":" + operacao("X", "[\"X\"]", null,
                "{\"400\":{\"description\":\"sem corpo\"},\"422\":{\"description\":\"json puro\",\"content\":{\"application/json\":"
                        + "{\"schema\":{\"$ref\":\"#/components/schemas/ProblemDetails\"}}}}}") + "}}", SEM_SCHEMAS);

        var v = ContratoOpenApi.violacoes(d, List.of(), Set.of("POST /api/v1/x"));

        assertEquals(List.of("POST /api/v1/x: resposta 400 sem corpo ProblemDetails",
                "POST /api/v1/x: resposta 422 deve ser application/problem+json com ProblemDetails"), v);
    }

    @Test
    void deveAceitar401E403SemCorpoPoisVemDaCamadaDeSegurancaDoQuarkus() {
        var d = doc("{\"/api/v1/x\":{\"get\":" + operacao("X", "[\"X\"]", "[{\"bearerAuth\":[]}]",
                "{\"401\":{\"description\":\"sem token\"},\"403\":{\"description\":\"sem papel\"}}") + "}}", SEM_SCHEMAS);

        assertEquals(List.of(), ContratoOpenApi.violacoes(d, List.of(), Set.of("GET /api/v1/x")));
    }

    @Test
    void deveProibirSenhaHashNumeroECvvDoCartaoNasRespostasMasNaoNasEntradas() {
        String schemas = "{\"ProblemDetails\":{\"type\":\"object\"},"
                + "\"CartaoRequest\":{\"properties\":{\"numero\":{},\"cvv\":{}}},"
                + "\"UsuarioResponse\":{\"properties\":{\"senhaHash\":{},\"nome\":{}}},"
                + "\"PagamentoResponse\":{\"properties\":{\"cartao\":{\"$ref\":\"#/components/schemas/CartaoResponse\"}}},"
                + "\"CartaoResponse\":{\"properties\":{\"numero\":{},\"bandeira\":{}}}}";
        var d = doc("{\"/api/v1/x\":{\"post\":{\"summary\":\"X\",\"tags\":[\"X\"],"
                + "\"requestBody\":{\"content\":{\"application/json\":{\"schema\":{\"$ref\":\"#/components/schemas/CartaoRequest\"}}}},"
                + "\"responses\":{\"200\":{\"description\":\"ok\",\"content\":{\"application/json\":{\"schema\":{\"$ref\":\"#/components/schemas/PagamentoResponse\"}}}},"
                + "\"201\":{\"description\":\"ok\",\"content\":{\"application/json\":{\"schema\":{\"$ref\":\"#/components/schemas/UsuarioResponse\"}}}}}}}}", schemas);

        var v = ContratoOpenApi.violacoes(d, List.of(), Set.of("POST /api/v1/x"));

        assertEquals(List.of("schema de resposta CartaoResponse expõe o campo proibido 'numero'",
                "schema de resposta UsuarioResponse expõe o campo proibido 'senhaHash'"), v);
    }

    @Test
    void deveApontarReferenciaParaSchemaQueNaoFoiDefinido() {
        var d = doc("{\"/api/v1/x\":{\"get\":" + operacao("X", "[\"X\"]", null,
                "{\"400\":" + PROBLEMA + "}") + "}}", "{}");

        assertEquals(List.of("referência a schema inexistente: ProblemDetails"),
                ContratoOpenApi.violacoes(d, List.of(), Set.of("GET /api/v1/x")));
    }

    @Test
    void deveRecusarExemploComDadosQueParecemReais() {
        String schemas = "{\"ProblemDetails\":{\"type\":\"object\"},\"Pessoa\":{\"properties\":{"
                + "\"email\":{\"examples\":[\"maria@gmail.com\"]},\"cpf\":{\"examples\":[\"123.456.789-09\"]},"
                + "\"cnpj\":{\"examples\":[\"12345678000195\"]},\"cartao\":{\"examples\":[\"5500000000000004\"]},"
                + "\"ok1\":{\"examples\":[\"ana@exemplo.com\",\"529.982.247-25\",\"11.222.333/0001-81\",\"4111111111111111\"]}}}}";
        var d = doc("{\"/api/v1/x\":{\"get\":" + operacao("X", "[\"X\"]", null, "{\"200\":{\"description\":\"ok\"}}") + "}}",
                schemas);

        var v = ContratoOpenApi.violacoes(d, List.of(), Set.of("GET /api/v1/x"));

        assertEquals(4, v.size(), v.toString());
        assertTrue(v.stream().anyMatch(s -> s.contains("e-mail") && s.contains("maria@gmail.com")));
        assertTrue(v.stream().anyMatch(s -> s.contains("CPF") && s.contains("123.456.789-09")));
        assertTrue(v.stream().anyMatch(s -> s.contains("CNPJ") && s.contains("12345678000195")));
        assertTrue(v.stream().anyMatch(s -> s.contains("cartão") && s.contains("5500000000000004")));
    }

    @Test
    void deveRecusarExemploComCnpjAlfanumericoQueNaoEODeTeste() {
        String schemas = "{\"ProblemDetails\":{\"type\":\"object\"},\"Pessoa\":{\"properties\":{"
                + "\"mascarado\":{\"examples\":[\"12.ABC.345/01DE-35\"]},"
                + "\"semMascara\":{\"examples\":[\"ab12cd34ef5602\"]}}}}";
        var d = doc("{\"/api/v1/x\":{\"get\":" + operacao("X", "[\"X\"]", null, "{\"200\":{\"description\":\"ok\"}}") + "}}",
                schemas);

        var v = ContratoOpenApi.violacoes(d, List.of(), Set.of("GET /api/v1/x"));

        assertEquals(2, v.size(), v.toString());
        assertTrue(v.stream().anyMatch(s -> s.contains("CNPJ") && s.contains("12.ABC.345/01DE-35")));
        assertTrue(v.stream().anyMatch(s -> s.contains("CNPJ") && s.contains("ab12cd34ef5602")));
    }

    @Test
    void deveMontarOCaminhoDoCodigoComPrefixoBarrasERegexDeParametro() {
        assertEquals("/api/v1/pedidos/{codigo}/cancelar", ContratoOpenApi.normalizar("/pedidos", "{codigo}/cancelar"));
        assertEquals("/api/v1/auth", ContratoOpenApi.normalizar("auth/", ""));
        assertEquals("/api/v1/x/{id}", ContratoOpenApi.normalizar("/x", "/{id:\\d+}"));
        assertTrue(ContratoOpenApi.operacoesDoDocumento(Map.of()).isEmpty());
    }
}
