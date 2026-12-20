package br.com.juliherms;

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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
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
        var largada = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        List<Future<Integer>> resultados = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            var corpo = Dados.cliente(email, Dados.cpf());
            Callable<Integer> tarefa = () -> {
                largada.await();
                return Api.post("/clientes", corpo).extract().statusCode();
            };
            resultados.add(executor.submit(tarefa));
        }
        largada.countDown();
        List<Integer> status = new ArrayList<>();
        for (var f : resultados) {
            status.add(f.get());
        }
        executor.shutdown();
        assertEquals(1, status.stream().filter(s -> s == 201).count(), "status: " + status);
        assertEquals(1, status.stream().filter(s -> s == 409).count(), "status: " + status);
    }
}
