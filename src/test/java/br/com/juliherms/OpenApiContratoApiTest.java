package br.com.juliherms;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.juliherms.support.Api;
import br.com.juliherms.support.ContratoOpenApi;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Fatia 8: contrato OpenAPI publicado em {@code /q/openapi} e teste-guarda. Os domínios ainda sem documentação ficam
 * em {@link #PENDENTES}; cada ticket da fatia remove o seu e, ao fim, a lista some.
 */
@io.quarkus.test.junit.QuarkusTest
class OpenApiContratoApiTest {

    /** Prefixos de caminho dos domínios ainda não documentados (vazia desde o T5; some no T6). */
    private static final List<String> PENDENTES = List.of();

    private static final String PROBLEM_JSON = "application/problem+json";

    private static Map<String, Object> docLido;

    /** Lido na primeira necessidade: o RestAssured só aponta para a porta de teste depois que o Quarkus sobe. */
    private static synchronized Map<String, Object> doc() {
        if (docLido == null) {
            String json = given().accept("application/json").get("/q/openapi?format=json").then().statusCode(200).extract().asString();
            docLido = JsonMapper.builder().build().readValue(json, new TypeReference<Map<String, Object>>() {
            });
        }
        return docLido;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapa(Object o) {
        return (Map<String, Object>) o;
    }

    private static Map<String, Object> operacao(String metodo, String caminho) {
        var item = mapa(mapa(doc().get("paths")).get(caminho));
        assertNotNull(item, "caminho ausente no contrato: " + caminho);
        var op = item.get(metodo);
        assertNotNull(op, "operação ausente no contrato: " + metodo.toUpperCase() + " " + caminho);
        return mapa(op);
    }

    private static Map<String, Object> resposta(String metodo, String caminho, String codigo) {
        var r = mapa(operacao(metodo, caminho).get("responses")).get(codigo);
        assertNotNull(r, metodo.toUpperCase() + " " + caminho + " não declara a resposta " + codigo);
        return mapa(r);
    }

    private static String refDe(Map<String, Object> resposta, String tipoMidia) {
        return (String) mapa(mapa(mapa(resposta.get("content")).get(tipoMidia)).get("schema")).get("$ref");
    }

    @Test
    void deveDescreverAApiEmPortuguesSemContatoNemLicenca() {
        assertTrue(((String) doc().get("openapi")).startsWith("3."));
        var info = mapa(doc().get("info"));
        assertEquals("Delivery API", info.get("title"));
        assertFalse(((String) info.get("description")).isBlank());
        assertNotNull(info.get("version"));
        assertNull(info.get("contact"));
        assertNull(info.get("license"));
    }

    @Test
    void deveUsarOPrefixoDaApiEmTodosOsCaminhos() {
        var caminhos = mapa(doc().get("paths")).keySet();

        caminhos.forEach(c -> assertTrue(c.startsWith("/api/v1/"), "caminho sem o prefixo /api/v1: " + c));
        assertTrue(caminhos.containsAll(List.of("/api/v1/auth/login", "/api/v1/auth/mfa/verificar", "/api/v1/auth/mfa/reenviar")));
    }

    @Test
    void deveManterOContratoCompletoEConsistenteComOCodigoEmTodosOsEndpoints() {
        var doCodigo = ContratoOpenApi.operacoesDoCodigo(Path.of("target/classes"), "br/com/juliherms",
                Thread.currentThread().getContextClassLoader());
        assertTrue(doCodigo.size() >= 45, "poucas operações lidas do código: " + doCodigo.size());

        var violacoes = ContratoOpenApi.violacoes(doc(), PENDENTES, doCodigo);

        assertTrue(violacoes.isEmpty(), "Contrato OpenAPI fora do padrão:\n - " + String.join("\n - ", violacoes));
    }

    @Test
    void deveDeclararOEsquemaBearerJwtEExigirOPapelSoNosEndpointsProtegidos() {
        var esquema = mapa(mapa(mapa(doc().get("components")).get("securitySchemes")).get("bearerAuth"));
        assertEquals("http", esquema.get("type"));
        assertEquals("bearer", esquema.get("scheme"));
        assertEquals("JWT", esquema.get("bearerFormat"));

        assertEquals(List.of(Map.of("bearerAuth", List.of("ADMIN"))), operacao("get", "/api/v1/admin/pedidos").get("security"));
        for (String publico : List.of("/api/v1/auth/login", "/api/v1/auth/mfa/verificar", "/api/v1/auth/mfa/reenviar")) {
            assertNull(operacao("post", publico).get("security"), "endpoint público com exigência de segurança: " + publico);
        }
        assertNull(operacao("get", "/api/v1/restaurantes").get("security"));
        assertNull(operacao("post", "/api/v1/clientes").get("security"));
    }

    @Test
    void deveExigirOPapelCertoNosEndpointsDeClientesERestaurantes() {
        for (String op : List.of("get /api/v1/clientes/me", "put /api/v1/clientes/me")) {
            assertEquals(List.of(Map.of("bearerAuth", List.of("CLIENTE"))), operacao(op.split(" ")[0], op.split(" ")[1]).get("security"), op);
        }
        for (String op : List.of("get /api/v1/restaurantes/me", "patch /api/v1/restaurantes/me/abertura",
                "post /api/v1/restaurantes/me/categorias", "get /api/v1/restaurantes/me/categorias",
                "put /api/v1/restaurantes/me/categorias/{codigo}", "delete /api/v1/restaurantes/me/categorias/{codigo}",
                "post /api/v1/restaurantes/me/produtos", "get /api/v1/restaurantes/me/produtos",
                "put /api/v1/restaurantes/me/produtos/{codigo}", "delete /api/v1/restaurantes/me/produtos/{codigo}")) {
            assertEquals(List.of(Map.of("bearerAuth", List.of("RESTAURANTE"))), operacao(op.split(" ")[0], op.split(" ")[1]).get("security"), op);
        }
        for (String op : List.of("post /api/v1/clientes", "post /api/v1/restaurantes", "get /api/v1/restaurantes",
                "get /api/v1/restaurantes/{codigo}/cardapio")) {
            assertNull(operacao(op.split(" ")[0], op.split(" ")[1]).get("security"), "público com exigência: " + op);
        }
    }

    /** Códigos de resposta exatos: o que falta ou sobra aqui é contrato errado (O19: erros de regra só onde ocorrem). */
    @Test
    void deveDeclararOsCodigosDeRespostaSoOndeOcorremEmClientesERestaurantes() {
        Map<String, String> esperado = new java.util.LinkedHashMap<>();
        esperado.put("post /api/v1/clientes", "201 400 409");
        esperado.put("get /api/v1/clientes/me", "200 401 403");
        esperado.put("put /api/v1/clientes/me", "200 400 401 403");
        esperado.put("post /api/v1/restaurantes", "201 400 409");
        esperado.put("get /api/v1/restaurantes", "200 400 404");
        esperado.put("get /api/v1/restaurantes/{codigo}/cardapio", "200 404");
        esperado.put("get /api/v1/restaurantes/me", "200 401 403");
        esperado.put("patch /api/v1/restaurantes/me/abertura", "200 400 401 403 422");
        esperado.put("post /api/v1/restaurantes/me/categorias", "201 400 401 403 409");
        esperado.put("get /api/v1/restaurantes/me/categorias", "200 401 403");
        esperado.put("put /api/v1/restaurantes/me/categorias/{codigo}", "200 400 401 403 404 409");
        esperado.put("delete /api/v1/restaurantes/me/categorias/{codigo}", "204 401 403 404 422");
        esperado.put("post /api/v1/restaurantes/me/produtos", "201 400 401 403 404 409");
        esperado.put("get /api/v1/restaurantes/me/produtos", "200 400 401 403 404");
        esperado.put("put /api/v1/restaurantes/me/produtos/{codigo}", "200 400 401 403 404 409");
        esperado.put("delete /api/v1/restaurantes/me/produtos/{codigo}", "204 401 403 404");

        conferirCodigos(esperado);
    }

    /** Compara, operação a operação, os códigos de resposta declarados com os esperados, acumulando as divergências. */
    private static void conferirCodigos(Map<String, String> esperado) {
        List<String> divergencias = new java.util.ArrayList<>();
        esperado.forEach((op, codigos) -> {
            String metodo = op.split(" ")[0];
            String caminho = op.split(" ")[1];
            var declarados = mapa(operacao(metodo, caminho).get("responses")).keySet().stream().sorted().toList();
            if (!List.of(codigos.split(" ")).equals(declarados)) {
                divergencias.add(op.toUpperCase() + ": esperado " + codigos + ", declarado " + String.join(" ", declarados));
            }
        });
        assertTrue(divergencias.isEmpty(), "Códigos de resposta divergentes:\n - " + String.join("\n - ", divergencias));
    }

    /** Pedidos do cliente: 409 só onde há transição (cancelar) e 422 só na criação (O19). */
    @Test
    void deveDeclararOsCodigosDeRespostaSoOndeOcorremEmPedidosEPagamento() {
        Map<String, String> esperado = new java.util.LinkedHashMap<>();
        esperado.put("post /api/v1/pedidos", "201 400 401 403 404 422");
        esperado.put("get /api/v1/pedidos", "200 400 401 403 404");
        esperado.put("get /api/v1/pedidos/{codigo}", "200 401 403 404");
        esperado.put("get /api/v1/pedidos/{codigo}/status", "200 401 403 404");
        esperado.put("post /api/v1/pedidos/{codigo}/cancelar", "200 400 401 403 404 409");
        esperado.put("get /api/v1/pedidos/{codigo}/acompanhamento", "200 401 403 404");
        esperado.put("post /api/v1/pagamentos/{codigo}/simular-confirmacao", "200 401 403 404 409");

        conferirCodigos(esperado);
    }

    @Test
    void deveExigirOPapelCertoNosPedidosEPresentarASimulacaoNoPerfilDeTeste() {
        for (String op : List.of("post /api/v1/pedidos", "get /api/v1/pedidos", "get /api/v1/pedidos/{codigo}",
                "get /api/v1/pedidos/{codigo}/status", "post /api/v1/pedidos/{codigo}/cancelar",
                "get /api/v1/pedidos/{codigo}/acompanhamento")) {
            assertEquals(List.of(Map.of("bearerAuth", List.of("CLIENTE"))), operacao(op.split(" ")[0], op.split(" ")[1]).get("security"), op);
        }
        // O12: a rota de simulação existe nos perfis dev e test (e é o único caso de dois papéis).
        var simular = operacao("post", "/api/v1/pagamentos/{codigo}/simular-confirmacao");
        assertEquals(List.of(Map.of("bearerAuth", List.of("CLIENTE", "ADMIN"))), simular.get("security"));
        assertTrue(((String) simular.get("description")).contains("dev"), "a descrição deve avisar que só existe em dev e test");
    }

    @SuppressWarnings("unchecked")
    @Test
    void deveTrazerExemplosDePedidoEmDinheiroPixECartao() {
        var corpo = mapa(mapa(mapa(operacao("post", "/api/v1/pedidos").get("requestBody")).get("content")).get("application/json"));
        var exemplos = mapa(corpo.get("examples"));
        assertEquals(List.of("cartao", "dinheiro", "pix"), exemplos.keySet().stream().sorted().toList());

        var dinheiro = mapa(mapa(exemplos.get("dinheiro")).get("value"));
        assertEquals("DINHEIRO", dinheiro.get("formaPagamento"));
        assertNotNull(dinheiro.get("trocoPara"));
        var pix = mapa(mapa(exemplos.get("pix")).get("value"));
        assertEquals("PIX", pix.get("formaPagamento"));
        assertNull(pix.get("trocoPara"));
        assertNull(pix.get("cartao"));
        var cartao = mapa(mapa(mapa(exemplos.get("cartao")).get("value")).get("cartao"));
        assertEquals("4111111111111111", cartao.get("numero"));
        assertFalse(((String) cartao.get("numero")).endsWith("0000"), "o cartão de exemplo não pode ser o que a simulação recusa");
        // O exemplo de PIX/cartão usa itens (preço nunca vem do cliente).
        ((List<Map<String, Object>>) pix.get("itens")).forEach(i -> assertNull(i.get("preco")));
    }

    @Test
    void deveTrazerExemplosFicticiosNosDtosDePedido() {
        var schemas = mapa(mapa(doc().get("components")).get("schemas"));
        var cartao = mapa(mapa(schemas.get("CartaoRequest")).get("properties"));
        assertEquals(List.of("4111111111111111"), mapa(cartao.get("numero")).get("examples"));
        assertFalse(((String) ((List<?>) mapa(cartao.get("numero")).get("examples")).get(0)).endsWith("0000"));
        assertNotNull(mapa(cartao.get("cvv")).get("examples"));
        var criar = mapa(mapa(schemas.get("CriarPedidoRequest")).get("properties"));
        assertEquals(List.of("PIX"), mapa(criar.get("formaPagamento")).get("examples"));
        var pedido = mapa(mapa(schemas.get("PedidoResponse")).get("properties"));
        for (String campo : List.of("codigo", "status", "formaPagamento", "subtotal", "taxaEntrega", "total", "criadoEm")) {
            assertNotNull(mapa(pedido.get(campo)).get("examples"), "PedidoResponse." + campo + " sem exemplo");
        }
        var pagamento = mapa(mapa(schemas.get("PagamentoResponse")).get("properties"));
        assertEquals(List.of("1111"), mapa(pagamento.get("ultimos4Digitos")).get("examples"));
        var evento = mapa(mapa(schemas.get("TransicaoResponse")).get("properties"));
        for (String campo : List.of("statusAnterior", "statusNovo", "alteradoPor", "motivo", "alteradoEm", "entregador")) {
            assertNotNull(mapa(evento.get(campo)).get("description"), "TransicaoResponse." + campo + " sem descrição");
        }
    }

    @Test
    void deveDocumentarOPedidoSemExporNumeroNemCvvDoCartaoNasRespostas() {
        var schemas = mapa(mapa(doc().get("components")).get("schemas"));
        // O cartão entra só na requisição; na resposta aparecem os 4 últimos dígitos e a bandeira.
        assertTrue(mapa(mapa(schemas.get("CartaoRequest")).get("properties")).keySet().containsAll(List.of("numero", "cvv")));
        var pagamento = mapa(mapa(schemas.get("PagamentoResponse")).get("properties")).keySet();
        assertTrue(pagamento.containsAll(List.of("ultimos4Digitos", "bandeira")), "propriedades: " + pagamento);
        assertFalse(pagamento.contains("numero") || pagamento.contains("cvv"));
        assertEquals("#/components/schemas/PedidoResponse", refDe(resposta("post", "/api/v1/pedidos", "201"), "application/json"));
    }

    @Test
    void deveDocumentarOAcompanhamentoPorSseComOsEventosEOFechamentoDoStream() {
        var ok = resposta("get", "/api/v1/pedidos/{codigo}/acompanhamento", "200");
        var conteudo = mapa(ok.get("content"));
        assertEquals(List.of("text/event-stream"), List.copyOf(conteudo.keySet()));
        String descricao = (String) ok.get("description");
        for (String termo : List.of("status", "ENTREGUE", "CANCELADO", "keep-alive", "Bearer")) {
            assertTrue(descricao.contains(termo), "a descrição do SSE deve citar '" + termo + "': " + descricao);
        }
        @SuppressWarnings("unchecked")
        var eventos = ((List<Map<String, Object>>) mapa(mapa(conteudo.get("text/event-stream")).get("schema")).get("oneOf")).stream()
                .map(o -> (String) o.get("$ref")).toList();
        assertEquals(List.of("#/components/schemas/EstadoAtualResponse", "#/components/schemas/TransicaoResponse"), eventos);
        var transicao = mapa(mapa(mapa(doc().get("components")).get("schemas")).get("TransicaoResponse"));
        assertTrue(mapa(transicao.get("properties")).keySet().containsAll(
                List.of("statusAnterior", "statusNovo", "alteradoPor", "motivo", "alteradoEm", "entregador")));
    }

    /** Restaurante, entregadores e entregas: 409 só onde há transição e 422 só onde há regra de aptidão (O19). */
    @Test
    void deveDeclararOsCodigosDeRespostaSoOndeOcorremEmPedidosDoRestauranteEntregadoresEEntregas() {
        Map<String, String> esperado = new java.util.LinkedHashMap<>();
        esperado.put("get /api/v1/restaurantes/me/pedidos", "200 400 401 403 404");
        esperado.put("get /api/v1/restaurantes/me/pedidos/{codigo}", "200 401 403 404");
        esperado.put("post /api/v1/restaurantes/me/pedidos/{codigo}/aceitar", "200 401 403 404 409");
        esperado.put("post /api/v1/restaurantes/me/pedidos/{codigo}/pronto", "200 401 403 404 409");
        esperado.put("post /api/v1/restaurantes/me/pedidos/{codigo}/recusar", "200 400 401 403 404 409");
        esperado.put("post /api/v1/entregadores", "201 400 409");
        esperado.put("patch /api/v1/entregadores/me/disponibilidade", "200 400 401 403 422");
        esperado.put("get /api/v1/entregas/disponiveis", "200 400 401 403 404 422");
        esperado.put("get /api/v1/entregas/minhas", "200 400 401 403 404");
        esperado.put("get /api/v1/entregas/{codigo}", "200 401 403 404");
        esperado.put("post /api/v1/entregas/{codigo}/aceitar", "200 401 403 404 409 422");
        esperado.put("post /api/v1/entregas/{codigo}/retirar", "200 401 403 404 409");
        esperado.put("post /api/v1/entregas/{codigo}/entregue", "200 401 403 404 409");
        esperado.put("post /api/v1/entregas/{codigo}/desistir", "200 400 401 403 404 409");

        conferirCodigos(esperado);
    }

    @Test
    void deveExigirOPapelCertoNosPedidosDoRestauranteNasEntregasEAbrirOCadastroDeEntregador() {
        for (String op : List.of("get /api/v1/restaurantes/me/pedidos", "get /api/v1/restaurantes/me/pedidos/{codigo}",
                "post /api/v1/restaurantes/me/pedidos/{codigo}/aceitar", "post /api/v1/restaurantes/me/pedidos/{codigo}/pronto",
                "post /api/v1/restaurantes/me/pedidos/{codigo}/recusar")) {
            assertEquals(List.of(Map.of("bearerAuth", List.of("RESTAURANTE"))), operacao(op.split(" ")[0], op.split(" ")[1]).get("security"), op);
        }
        for (String op : List.of("patch /api/v1/entregadores/me/disponibilidade", "get /api/v1/entregas/disponiveis",
                "get /api/v1/entregas/minhas", "get /api/v1/entregas/{codigo}", "post /api/v1/entregas/{codigo}/aceitar",
                "post /api/v1/entregas/{codigo}/retirar", "post /api/v1/entregas/{codigo}/entregue",
                "post /api/v1/entregas/{codigo}/desistir")) {
            assertEquals(List.of(Map.of("bearerAuth", List.of("ENTREGADOR"))), operacao(op.split(" ")[0], op.split(" ")[1]).get("security"), op);
        }
        assertNull(operacao("post", "/api/v1/entregadores").get("security"), "o cadastro de entregador é público");
    }

    /** O9: a lista de disponíveis é paginada e tipada; o cliente só aparece depois do aceite. */
    @Test
    void deveDocumentarAListaDeEntregasDisponiveisPaginadaESemDadosDoCliente() {
        assertEquals("#/components/schemas/PaginaEntregaDisponivelResponse",
                refDe(resposta("get", "/api/v1/entregas/disponiveis", "200"), "application/json"));
        var schemas = mapa(mapa(doc().get("components")).get("schemas"));
        var pagina = mapa(mapa(schemas.get("PaginaEntregaDisponivelResponse")).get("properties"));
        assertTrue(pagina.keySet().containsAll(List.of("content", "page", "size", "totalElements")), "propriedades: " + pagina.keySet());
        assertEquals("#/components/schemas/EntregaDisponivelResponse", mapa(mapa(pagina.get("content")).get("items")).get("$ref"));

        var disponivel = mapa(mapa(schemas.get("EntregaDisponivelResponse")).get("properties")).keySet();
        assertTrue(disponivel.containsAll(List.of("codigo", "restaurante", "entregaBairro", "entregaCidade", "taxaEntrega", "formaPagamento")),
                "propriedades: " + disponivel);
        for (String proibido : List.of("cliente", "clienteNome", "telefone", "enderecoEntrega", "trocoPara", "logradouro", "cpf", "email")) {
            assertFalse(disponivel.contains(proibido), "a lista de disponíveis expõe '" + proibido + "'");
        }

        // Depois do aceite o entregador vê o cliente (nome e telefone), nunca CPF nem e-mail.
        var entrega = mapa(mapa(schemas.get("EntregaResponse")).get("properties")).keySet();
        assertTrue(entrega.containsAll(List.of("cliente", "enderecoEntrega", "trocoPara")), "propriedades: " + entrega);
        String refCliente = (String) mapa(mapa(mapa(schemas.get("EntregaResponse")).get("properties")).get("cliente")).get("$ref");
        var cliente = mapa(mapa(schemas.get(refCliente.substring(refCliente.lastIndexOf('/') + 1))).get("properties")).keySet();

        assertEquals(List.of("nome", "telefone"), cliente.stream().sorted().toList());
    }

    @Test
    void deveTrazerExemploFicticioNoCadastroDeEntregadorEPaginarOsPedidosDoRestaurante() {
        var schemas = mapa(mapa(doc().get("components")).get("schemas"));
        var entregador = mapa(mapa(schemas.get("CadastrarEntregadorRequest")).get("properties"));
        assertEquals(List.of("529.982.247-25"), mapa(entregador.get("cpf")).get("examples"));
        assertEquals(List.of("carlos.souza@exemplo.com"), mapa(entregador.get("email")).get("examples"));
        assertNotNull(mapa(entregador.get("veiculo")).get("examples"));
        assertEquals("#/components/schemas/PaginaPedidoResumoResponse",
                refDe(resposta("get", "/api/v1/restaurantes/me/pedidos", "200"), "application/json"));
        assertEquals("#/components/schemas/PedidoResponse",
                refDe(resposta("post", "/api/v1/restaurantes/me/pedidos/{codigo}/recusar", "200"), "application/json"));
        assertEquals("#/components/schemas/EntregaResponse",
                refDe(resposta("post", "/api/v1/entregas/{codigo}/aceitar", "200"), "application/json"));
    }

    /** Admin: 409 só nas duas mutações de estado; as listagens não têm 409 (O19). */
    @Test
    void deveDeclararOsCodigosDeRespostaSoOndeOcorremNoAdmin() {
        Map<String, String> esperado = new java.util.LinkedHashMap<>();
        esperado.put("get /api/v1/admin/restaurantes", "200 400 401 403 404");
        esperado.put("patch /api/v1/admin/restaurantes/{codigo}/status", "200 400 401 403 404 409");
        esperado.put("patch /api/v1/admin/entregadores/{codigo}/status", "200 400 401 403 404 409");
        esperado.put("get /api/v1/admin/pedidos", "200 400 401 403 404");
        esperado.put("post /api/v1/admin/pedidos/{codigo}/cancelar", "200 400 401 403 404 409");

        conferirCodigos(esperado);
    }

    /** O6: todo endpoint de admin exige ADMIN e declara 401 e 403. */
    @Test
    void deveExigirOPapelAdminEDeclarar401E403EmTodoEndpointDeAdmin() {
        int total = 0;
        for (var caminho : mapa(doc().get("paths")).entrySet()) {
            if (!caminho.getKey().startsWith("/api/v1/admin/")) {
                continue;
            }
            for (var op : mapa(caminho.getValue()).entrySet()) {
                total++;
                String nome = op.getKey().toUpperCase() + " " + caminho.getKey();
                assertEquals(List.of(Map.of("bearerAuth", List.of("ADMIN"))), mapa(op.getValue()).get("security"), nome);
                var respostas = mapa(mapa(op.getValue()).get("responses"));
                assertTrue(respostas.containsKey("401") && respostas.containsKey("403"), nome + " sem 401/403");
            }
        }
        assertEquals(5, total, "operações de admin no contrato");
        assertEquals("#/components/schemas/PaginaPedidoResumoResponse",
                refDe(resposta("get", "/api/v1/admin/pedidos", "200"), "application/json"));
        assertEquals("#/components/schemas/RestauranteResponse",
                refDe(resposta("patch", "/api/v1/admin/restaurantes/{codigo}/status", "200"), "application/json"));
        assertEquals("#/components/schemas/PedidoResponse",
                refDe(resposta("post", "/api/v1/admin/pedidos/{codigo}/cancelar", "200"), "application/json"));
    }

    @Test
    void deveDocumentarOCadastroDeClienteComCorpoEmplo409ComProblemDetails() {
        var criado = resposta("post", "/api/v1/clientes", "201");
        assertEquals("#/components/schemas/ClienteResponse", refDe(criado, "application/json"));
        assertNotNull(mapa(criado.get("headers")).get("Location"));
        assertEquals("#/components/schemas/ProblemDetails", refDe(resposta("post", "/api/v1/clientes", "409"), PROBLEM_JSON));
        assertEquals("#/components/schemas/CadastrarClienteRequest", (String) mapa(mapa(mapa(
                operacao("post", "/api/v1/clientes").get("requestBody")).get("content")).get("application/json")).values().stream()
                .map(o -> mapa(o).get("$ref")).findFirst().orElseThrow());
    }

    @Test
    void deveTrazerExemplosFicticiosNosCadastros() {
        var schemas = mapa(mapa(doc().get("components")).get("schemas"));
        var cliente = mapa(mapa(schemas.get("CadastrarClienteRequest")).get("properties"));
        assertEquals(List.of("529.982.247-25"), mapa(cliente.get("cpf")).get("examples"));
        assertEquals(List.of("maria.silva@exemplo.com"), mapa(cliente.get("email")).get("examples"));
        var restaurante = mapa(mapa(schemas.get("CadastrarRestauranteRequest")).get("properties"));
        assertEquals(List.of("11.222.333/0001-81"), mapa(restaurante.get("cnpj")).get("examples"));
        assertEquals(List.of("joao.pereira@exemplo.com"), mapa(restaurante.get("email")).get("examples"));
        var endereco = mapa(mapa(schemas.get("EnderecoRequest")).get("properties"));
        assertEquals(List.of("01001-000"), mapa(endereco.get("cep")).get("examples"));
    }

    @Test
    void deveDocumentarOLoginComOTokenOuODesafioDaMfa() {
        var schema = mapa(mapa(mapa(resposta("post", "/api/v1/auth/login", "200").get("content")).get("application/json")).get("schema"));

        @SuppressWarnings("unchecked")
        var opcoes = ((List<Map<String, Object>>) schema.get("oneOf")).stream().map(o -> (String) o.get("$ref")).toList();
        assertEquals(List.of("#/components/schemas/LoginResponse", "#/components/schemas/DesafioResponse"), opcoes);
        var schemas = mapa(mapa(doc().get("components")).get("schemas"));
        assertEquals(List.of("token", "expiresIn"), List.copyOf(mapa(mapa(schemas.get("LoginResponse")).get("properties")).keySet()));
        assertEquals(List.of("desafio", "expiraEm"), List.copyOf(mapa(mapa(schemas.get("DesafioResponse")).get("properties")).keySet()));
    }

    @Test
    void deveDocumentarOsErrosDoAuthSoOndeOcorrem() {
        var login = mapa(operacao("post", "/api/v1/auth/login").get("responses")).keySet();
        var verificar = mapa(operacao("post", "/api/v1/auth/mfa/verificar").get("responses")).keySet();
        var reenviar = mapa(operacao("post", "/api/v1/auth/mfa/reenviar").get("responses")).keySet();

        assertEquals(List.of("200", "400", "401", "503"), login.stream().sorted().toList());
        assertEquals(List.of("200", "400", "401"), verificar.stream().sorted().toList());
        assertEquals(List.of("200", "400", "401", "429", "503"), reenviar.stream().sorted().toList());
        for (String codigo : List.of("400", "401", "503")) {
            assertEquals("#/components/schemas/ProblemDetails",
                    refDe(resposta("post", "/api/v1/auth/login", codigo), PROBLEM_JSON));
        }
        var problema = mapa(mapa(mapa(doc().get("components")).get("schemas")).get("ProblemDetails"));
        assertTrue(mapa(problema.get("properties")).keySet().containsAll(List.of("type", "title", "status", "detail", "errors")));
    }

    @Test
    void deveDocumentarListagemPaginadaPorTipoConcretoComConteudoTipado() {
        var ref = refDe(resposta("get", "/api/v1/restaurantes", "200"), "application/json");
        assertEquals("#/components/schemas/PaginaRestauranteResumoResponse", ref);

        var schemas = mapa(mapa(doc().get("components")).get("schemas"));
        assertFalse(schemas.containsKey("Pagina"), "schema genérico Pagina no contrato");
        var props = mapa(mapa(schemas.get("PaginaRestauranteResumoResponse")).get("properties"));
        assertTrue(props.keySet().containsAll(List.of("content", "page", "size", "totalElements")));
        assertEquals("#/components/schemas/RestauranteResumoResponse", mapa(mapa(props.get("content")).get("items")).get("$ref"));
    }

    @Test
    void deveResponderOSwaggerUiNoPerfilDeTeste() {
        int status = given().redirects().follow(false).get("/q/swagger-ui").statusCode();
        assertTrue(status == 200 || status == 301 || status == 302 || status == 303 || status == 307, "status: " + status);
        given().get("/q/swagger-ui/").then().statusCode(200);
    }

    /** O contrato não pode prometer corpo que a API não devolve: confere com respostas reais. */
    @Test
    void deveDocumentarOsErrosComoARealidadeOsDevolve() {
        // 401 e 403 vêm da camada de segurança do Quarkus: sem corpo e sem content-type.
        var semToken = given().get("/api/v1/admin/pedidos");
        assertEquals(401, semToken.statusCode());
        assertEquals("", semToken.asString());
        assertTrue(semToken.contentType() == null || semToken.contentType().isEmpty(), "content-type: " + semToken.contentType());
        var papelErrado = given().header("Authorization", "Bearer " + Api.cadastrarClienteELogar()).get("/api/v1/admin/pedidos");
        assertEquals(403, papelErrado.statusCode());
        assertEquals("", papelErrado.asString());
        for (String codigo : List.of("401", "403")) {
            var documentada = resposta("get", "/api/v1/admin/pedidos", codigo);
            assertNull(documentada.get("content"), "401/403 documentados com corpo");
            assertTrue(((String) documentada.get("description")).contains("Sem corpo"), "descrição: " + documentada.get("description"));
        }

        // 400 (query validada) e 404 (parâmetro de caminho) saem como Problem Details.
        var queryInvalida = given().get("/api/v1/restaurantes?page=-1");
        assertEquals(400, queryInvalida.statusCode());
        assertEquals(PROBLEM_JSON, queryInvalida.contentType());
        assertEquals("#/components/schemas/ProblemDetails", refDe(resposta("get", "/api/v1/restaurantes", "400"), PROBLEM_JSON));
        var caminhoInvalido = given().header("Authorization", "Bearer " + Api.cadastrarClienteELogar()).get("/api/v1/pedidos/xyz");
        assertEquals(404, caminhoInvalido.statusCode());
        assertEquals(PROBLEM_JSON, caminhoInvalido.contentType());
        assertEquals("#/components/schemas/ProblemDetails", refDe(resposta("get", "/api/v1/pedidos/{codigo}", "404"), PROBLEM_JSON));

        // Enum inválido na query também resulta em 404 (e não 400).
        var enumInvalido = given().header("Authorization", "Bearer " + Api.tokenAdmin()).get("/api/v1/admin/pedidos?status=XYZ");
        assertEquals(404, enumInvalido.statusCode());
        assertEquals("#/components/schemas/ProblemDetails", refDe(resposta("get", "/api/v1/admin/pedidos", "404"), PROBLEM_JSON));
    }
}
