package br.com.juliherms;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;

import br.com.juliherms.support.Api;
import br.com.juliherms.support.Dados;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

@QuarkusTest
class CadastroApiTest {

    @Test
    void deveCadastrarClienteComDadosValidos() {
        String email = Dados.email();
        Api.post("/clientes", Dados.cliente(email, Dados.cpf()))
                .statusCode(201)
                .header("Location", endsWith("/api/v1/clientes/me"))
                .header("Location", not(containsString("/api/v1/api/v1")))
                .body("codigo", notNullValue())
                .body("email", equalTo(email))
                .body("enderecos[0].cep", equalTo("01001000"))
                .body("$", not(org.hamcrest.Matchers.hasKey("senha")))
                .body("$", not(org.hamcrest.Matchers.hasKey("senhaHash")));
    }

    @Test
    void deveRejeitarCadastroQuandoEmailJaExiste() {
        String email = Dados.email();
        Api.post("/clientes", Dados.cliente(email, Dados.cpf())).statusCode(201);
        Api.post("/clientes", Dados.cliente(email, Dados.cpf()))
                .statusCode(409)
                .contentType("application/problem+json")
                .body("status", equalTo(409));
    }

    @Test
    void deveRejeitarEmailIgualComCaixaDiferente() {
        String email = Dados.email();
        Api.post("/clientes", Dados.cliente(email, Dados.cpf())).statusCode(201);
        Api.post("/clientes", Dados.cliente(email.toUpperCase(), Dados.cpf())).statusCode(409);
    }

    @Test
    void deveRejeitarCadastroDeEntregadorComEmailDeCliente() {
        String email = Dados.email();
        Api.post("/clientes", Dados.cliente(email, Dados.cpf())).statusCode(201);
        Api.post("/entregadores", Dados.entregador(email, Dados.cpf())).statusCode(409);
    }

    @Test
    void deveRejeitarCpfComDigitoVerificadorErrado() {
        Api.post("/clientes", Dados.cliente(Dados.email(), "529.982.247-24"))
                .statusCode(400)
                .contentType("application/problem+json")
                .body("errors.campo", hasItem("cpf"));
    }

    @Test
    void deveRejeitarSenhaComSeteCaracteres() {
        var corpo = Dados.cliente(Dados.email(), Dados.cpf());
        corpo.put("senha", "1234567");
        Api.post("/clientes", corpo)
                .statusCode(400)
                .body("errors.campo", hasItem("senha"));
    }

    @Test
    void deveRejeitarCadastroSemEndereco() {
        var corpo = Dados.cliente(Dados.email(), Dados.cpf());
        corpo.remove("endereco");
        Api.post("/clientes", corpo).statusCode(400).body("errors.campo", hasItem("endereco"));
    }

    @Test
    void deveIndicarCampoAninhadoInvalidoDoEndereco() {
        var corpo = Dados.cliente(Dados.email(), Dados.cpf());
        var endereco = Dados.endereco();
        endereco.put("cep", "123");
        corpo.put("endereco", endereco);
        Api.post("/clientes", corpo).statusCode(400).body("errors.campo", hasItem("endereco.cep"));
    }

    @Test
    void deveRejeitarCpfDuplicadoEDesfazerOUsuarioCriado() {
        String cpf = Dados.cpf();
        Api.post("/clientes", Dados.cliente(Dados.email(), cpf)).statusCode(201);

        String emailSegundo = Dados.email();
        Api.post("/clientes", Dados.cliente(emailSegundo, cpf)).statusCode(409);

        // Se o usuário tivesse sobrado no banco, este cadastro (mesmo email, CPF novo) daria 409.
        Api.post("/clientes", Dados.cliente(emailSegundo, Dados.cpf())).statusCode(201);
    }

    @Test
    void deveIndicarSomenteOEmailRepetidoNosTresCadastros() {
        String email = Dados.email();
        Api.post("/clientes", Dados.cliente(email, Dados.cpf())).statusCode(201);
        for (var tentativa : List.of(
                Map.entry("/clientes", Dados.cliente(email, Dados.cpf())),
                Map.entry("/restaurantes", Dados.restaurante(email, Dados.cnpj())),
                Map.entry("/entregadores", Dados.entregador(email, Dados.cpf())))) {
            conflito(tentativa.getKey(), tentativa.getValue(), "Email já cadastrado.", "email");
        }
    }

    @Test
    void deveIndicarSomenteOCpfRepetidoSemGravarNada() {
        String cpfCliente = Dados.cpf();
        Api.post("/clientes", Dados.cliente(Dados.email(), cpfCliente)).statusCode(201);
        String email = Dados.email();
        conflito("/clientes", Dados.cliente(email, cpfCliente), "CPF já cadastrado.", "cpf");
        Api.post("/clientes", Dados.cliente(email, Dados.cpf())).statusCode(201);

        String cpfEntregador = Dados.cpf();
        Api.post("/entregadores", Dados.entregador(Dados.email(), cpfEntregador)).statusCode(201);
        email = Dados.email();
        conflito("/entregadores", Dados.entregador(email, cpfEntregador), "CPF já cadastrado.", "cpf");
        Api.post("/entregadores", Dados.entregador(email, Dados.cpf())).statusCode(201);
    }

    @Test
    void deveIndicarOEmailEODocumentoQuandoOsDoisJaExistem() {
        String email = Dados.email();
        String cpfCliente = Dados.cpf();
        Api.post("/clientes", Dados.cliente(email, cpfCliente)).statusCode(201);
        conflito("/clientes", Dados.cliente(email, cpfCliente),
                "Email já cadastrado. CPF já cadastrado.", "email", "cpf");

        String cpfEntregador = Dados.cpf();
        Api.post("/entregadores", Dados.entregador(Dados.email(), cpfEntregador)).statusCode(201);
        conflito("/entregadores", Dados.entregador(email, cpfEntregador),
                "Email já cadastrado. CPF já cadastrado.", "email", "cpf");

        String cnpj = Dados.cnpj();
        Api.post("/restaurantes", Dados.restaurante(Dados.email(), cnpj)).statusCode(201);
        conflito("/restaurantes", Dados.restaurante(email, cnpj),
                "Email já cadastrado. CNPJ já cadastrado.", "email", "cnpj")
                .body("type", equalTo("about:blank"))
                .body("title", equalTo("Conflito"))
                .body("errors.mensagem", contains("Email já cadastrado.", "CNPJ já cadastrado."));
    }

    @Test
    void deveValidarOCorpoAntesDeChecarDuplicidade() {
        String email = Dados.email();
        Api.post("/clientes", Dados.cliente(email, Dados.cpf())).statusCode(201);
        Api.post("/restaurantes", Dados.restaurante(email, "12ABC34501DE36"))
                .statusCode(400)
                .body("errors.campo", contains("cnpj"));
    }

    @Test
    void deveGravarCnpjEmMaiusculasSemMascara() {
        for (var caso : List.of(
                Map.entry("12.ABC.345/01DE-35", "12ABC34501DE35"),
                Map.entry("ab12cd34ef5602", "AB12CD34EF5602"),
                Map.entry("11.222.333/0001-81", "11222333000181"))) {
            Api.post("/restaurantes", Dados.restaurante(Dados.email(), caso.getKey()))
                    .statusCode(201)
                    .body("cnpj", equalTo(caso.getValue()));
        }
    }

    @Test
    void deveRejeitarCnpjForaDoFormato() {
        for (String cnpj : List.of("12ABC34501DE36", "11.222.333/0001-81abc", "12ABC34501DEA5",
                "12 ABC 345 01DE 35")) {
            Api.post("/restaurantes", Dados.restaurante(Dados.email(), cnpj))
                    .statusCode(400)
                    .body("errors.campo", contains("cnpj"));
        }
    }

    @Test
    void deveTratarComoMesmoCnpjOEnviadoEmMinusculasEComMascara() {
        String cnpj = Dados.cnpjAlfanumerico();
        Api.post("/restaurantes", Dados.restaurante(Dados.email(), cnpj)).statusCode(201);
        String mascarado = (cnpj.substring(0, 2) + "." + cnpj.substring(2, 5) + "." + cnpj.substring(5, 8) + "/"
                + cnpj.substring(8, 12) + "-" + cnpj.substring(12)).toLowerCase(java.util.Locale.ROOT);
        String email = Dados.email();
        conflito("/restaurantes", Dados.restaurante(email, mascarado), "CNPJ já cadastrado.", "cnpj");
        Api.post("/restaurantes", Dados.restaurante(email, Dados.cnpj())).statusCode(201);
    }

    private static io.restassured.response.ValidatableResponse conflito(String caminho, Object corpo, String detalhe,
            String... campos) {
        return Api.post(caminho, corpo)
                .statusCode(409)
                .contentType("application/problem+json")
                .body("status", equalTo(409))
                .body("detail", equalTo(detalhe))
                .body("errors.campo", contains(campos));
    }

    @Test
    void deveCadastrarEntregadorPendenteEIndisponivel() {
        Api.post("/entregadores", Dados.entregador(Dados.email(), Dados.cpf()))
                .statusCode(201)
                .header("Location", not(containsString("/api/v1/api/v1")))
                .body("status", equalTo("PENDENTE_APROVACAO"))
                .body("disponivel", equalTo(false));
    }

    @Test
    void deveCadastrarRestaurantePendenteEFechado() {
        Api.post("/restaurantes", Dados.restaurante(Dados.email(), Dados.cnpj()))
                .statusCode(201)
                .body("status", equalTo("PENDENTE_APROVACAO"))
                .body("aberto", equalTo(false))
                .body("taxaEntrega", equalTo(7.5f));
    }

    @Test
    void deveRejeitarRestauranteComCnpjDuplicado() {
        String cnpj = Dados.cnpj();
        Api.post("/restaurantes", Dados.restaurante(Dados.email(), cnpj)).statusCode(201);
        Api.post("/restaurantes", Dados.restaurante(Dados.email(), cnpj))
                .statusCode(409)
                .body("detail", containsString("CNPJ"));
    }

    @Test
    void deveRejeitarRestauranteComCnpjInvalidoOuTaxaNegativa() {
        var corpo = Dados.restaurante(Dados.email(), "11.222.333/0001-82");
        corpo.put("taxaEntrega", "-1.00");
        Api.post("/restaurantes", corpo)
                .statusCode(400)
                .body("errors.campo", hasItem("cnpj"))
                .body("errors.campo", hasItem("taxaEntrega"));
    }

    @Test
    void deveAceitarApenasUmCadastroQuandoDoisChegamJuntosComOMesmoEmail() throws Exception {
        String email = Dados.email();
        disputar("/clientes", "email", Dados.cliente(email, Dados.cpf()), Dados.cliente(email, Dados.cpf()));
    }

    @Test
    void deveAceitarApenasUmCadastroQuandoDoisChegamJuntosComOMesmoCpf() throws Exception {
        String cpf = Dados.cpf();
        disputar("/clientes", "cpf", Dados.cliente(Dados.email(), cpf), Dados.cliente(Dados.email(), cpf));
        String outro = Dados.cpf();
        disputar("/entregadores", "cpf", Dados.entregador(Dados.email(), outro), Dados.entregador(Dados.email(), outro));
    }

    @Test
    void deveAceitarApenasUmCadastroQuandoDoisChegamJuntosComOMesmoCnpj() throws Exception {
        String cnpj = Dados.cnpj();
        disputar("/restaurantes", "cnpj", Dados.restaurante(Dados.email(), cnpj),
                Dados.restaurante(Dados.email(), cnpj));
    }

    /** Dois cadastros ao mesmo tempo: um {@code 201} e um {@code 409} que diz qual campo se repetiu. */
    private static void disputar(String caminho, String campo, Object primeiro, Object segundo) throws Exception {
        var largada = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        List<Future<ExtractableResponse<Response>>> resultados = new ArrayList<>();
        for (Object corpo : List.of(primeiro, segundo)) {
            resultados.add(executor.submit(() -> {
                largada.await();
                return Api.post(caminho, corpo).extract();
            }));
        }
        largada.countDown();
        List<ExtractableResponse<Response>> respostas = new ArrayList<>();
        for (var f : resultados) {
            respostas.add(f.get());
        }
        executor.shutdown();
        var status = respostas.stream().map(ExtractableResponse::statusCode).sorted().toList();
        assertEquals(List.of(201, 409), status);
        var conflito = respostas.stream().filter(r -> r.statusCode() == 409).findFirst().orElseThrow();
        assertEquals(List.of(campo), conflito.jsonPath().getList("errors.campo"));
    }
}
