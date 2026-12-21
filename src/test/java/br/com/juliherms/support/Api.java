package br.com.juliherms.support;

import static io.restassured.RestAssured.given;

import io.restassured.http.ContentType;
import io.restassured.response.ValidatableResponse;
import java.util.Map;
import java.util.UUID;

/** Chamadas HTTP reutilizáveis nos testes. */
public final class Api {

    public static final String ADMIN_EMAIL = "admin@delivery.test";
    public static final String ADMIN_SENHA = "senhaAdmin123";

    private Api() {
    }

    /** Restaurante cadastrado: código, email e token do dono. */
    public record Rest(String codigo, String email, String token) {
    }

    public static ValidatableResponse post(String caminho, Object corpo) {
        return given().contentType(ContentType.JSON).body(corpo).when().post("/api/v1" + caminho).then();
    }

    public static ValidatableResponse get(String token, String caminho) {
        var req = given();
        if (token != null) {
            req = req.auth().oauth2(token);
        }
        return req.when().get("/api/v1" + caminho).then();
    }

    public static ValidatableResponse enviar(String metodo, String token, String caminho, Object corpo) {
        var req = given().contentType(ContentType.JSON);
        if (token != null) {
            req = req.auth().oauth2(token);
        }
        if (corpo != null) {
            req = req.body(corpo);
        }
        String url = "/api/v1" + caminho;
        return switch (metodo) {
            case "POST" -> req.when().post(url).then();
            case "PUT" -> req.when().put(url).then();
            case "PATCH" -> req.when().patch(url).then();
            case "DELETE" -> req.when().delete(url).then();
            default -> throw new IllegalArgumentException(metodo);
        };
    }

    /**
     * Faz o login e devolve o JWT. Para clientes, completa a MFA: lê o código de acesso enviado
     * ao e-mail (mailer em mock nos testes) e o devolve em {@code /auth/mfa/verificar}.
     */
    public static String tokenDe(String email, String senha) {
        var resposta = post("/auth/login", Map.of("email", email, "senha", senha)).statusCode(200).extract();
        String token = resposta.path("token");
        if (token != null) {
            return token;
        }
        String desafio = resposta.path("desafio");
        return verificarMfa(desafio, codigoEnviadoPara(email)).statusCode(200).extract().path("token");
    }

    public static ValidatableResponse verificarMfa(String desafio, String codigo) {
        return post("/auth/mfa/verificar", Map.of("desafio", desafio, "codigo", codigo));
    }

    /** Código de 6 dígitos do último e-mail enviado ao endereço (caixa em memória do mailer de teste). */
    public static String codigoEnviadoPara(String email) {
        var caixa = io.quarkus.arc.Arc.container().instance(io.quarkus.mailer.MockMailbox.class).get();
        var enviados = caixa.getMailsSentTo(email.toLowerCase());
        if (enviados.isEmpty()) {
            throw new AssertionError("Nenhum e-mail enviado para " + email);
        }
        var m = java.util.regex.Pattern.compile("\\b(\\d{6})\\b").matcher(enviados.get(enviados.size() - 1).getText());
        if (!m.find()) {
            throw new AssertionError("E-mail sem código de 6 dígitos");
        }
        return m.group(1);
    }

    public static int emailsEnviadosPara(String email) {
        var caixa = io.quarkus.arc.Arc.container().instance(io.quarkus.mailer.MockMailbox.class).get();
        return caixa.getMailsSentTo(email.toLowerCase()).size();
    }

    public static String tokenAdmin() {
        return tokenDe(ADMIN_EMAIL, ADMIN_SENHA);
    }

    public static String cadastrarClienteELogar() {
        String email = Dados.email();
        post("/clientes", Dados.cliente(email, Dados.cpf())).statusCode(201);
        return tokenDe(email, Dados.SENHA);
    }

    /** Cadastra um restaurante (fica PENDENTE_APROVACAO) e faz login do dono. */
    public static Rest restaurantePendente(String nome, String cidade) {
        String email = Dados.email();
        String codigo = post("/restaurantes", Dados.restaurante(email, Dados.cnpj(), nome, cidade))
                .statusCode(201).extract().path("codigo");
        return new Rest(codigo, email, tokenDe(email, Dados.SENHA));
    }

    public static Rest restaurantePendente() {
        return restaurantePendente("Pizzaria " + Dados.marca(), "São Paulo");
    }

    public static void mudarStatus(String codigo, String status) {
        enviar("PATCH", tokenAdmin(), "/admin/restaurantes/" + codigo + "/status", Map.of("status", status))
                .statusCode(200);
    }

    public static Rest restauranteAtivo(String nome, String cidade) {
        var r = restaurantePendente(nome, cidade);
        mudarStatus(r.codigo(), "ATIVO");
        return r;
    }

    public static Rest restauranteAtivo() {
        var r = restaurantePendente();
        mudarStatus(r.codigo(), "ATIVO");
        return r;
    }

    public static String criarCategoria(Rest dono, String nome, Integer ordem) {
        var corpo = new java.util.HashMap<String, Object>();
        corpo.put("nome", nome);
        corpo.put("ordemExibicao", ordem);
        return enviar("POST", dono.token(), "/restaurantes/me/categorias", corpo)
                .statusCode(201).extract().path("codigo");
    }

    public static Map<String, Object> produto(String nome, String preco, String categoria, Boolean disponivel) {
        var m = new java.util.HashMap<String, Object>();
        m.put("nome", nome);
        m.put("descricao", "Descrição de " + nome);
        m.put("preco", preco);
        m.put("categoriaCodigo", categoria);
        if (disponivel != null) {
            m.put("disponivel", disponivel);
        }
        return m;
    }

    public static String criarProduto(Rest dono, String nome, String preco, String categoria, Boolean disponivel) {
        return enviar("POST", dono.token(), "/restaurantes/me/produtos", produto(nome, preco, categoria, disponivel))
                .statusCode(201).extract().path("codigo");
    }

    public static UUID uuid() {
        return UUID.randomUUID();
    }

    /** Claim {@code sub} (codigo do usuário) de um JWT, sem validar a assinatura. */
    public static String subDe(String jwt) {
        String payload = new String(java.util.Base64.getUrlDecoder().decode(jwt.split("\\.")[1]), java.nio.charset.StandardCharsets.UTF_8);
        return io.restassured.path.json.JsonPath.from(payload).getString("sub");
    }
}
