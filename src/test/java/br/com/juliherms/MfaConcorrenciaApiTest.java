package br.com.juliherms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import br.com.juliherms.support.Api;
import br.com.juliherms.support.Dados;
import br.com.juliherms.support.RelogioControlavel;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Fatia 7 (T5): uso único e contagem de tentativas do código de acesso sob concorrência.
 * As requisições partem juntas (latch) e o {@link RelogioControlavel} as faz se encontrarem depois de lerem o
 * desafio e antes de qualquer commit, de modo que a sobreposição não depende da sorte do agendamento.
 */
@io.quarkus.test.junit.QuarkusTest
class MfaConcorrenciaApiTest {

    private static final String CODIGO_INVALIDO = "Código inválido ou expirado.";

    @Inject
    EntityManager em;
    @Inject
    RelogioControlavel relogio;

    @AfterEach
    void restaurarRelogio() {
        relogio.restaurar();
    }

    private record Aberto(String email, String desafio, String codigo) {
    }

    private Aberto desafioAberto() {
        String email = Dados.email();
        Api.post("/clientes", Dados.cliente(email, Dados.cpf())).statusCode(201);
        String desafio = Api.post("/auth/login", Dados.login(email, Dados.SENHA))
                .statusCode(200).extract().path("desafio");
        return new Aberto(email, desafio, Api.codigoEnviadoPara(email));
    }

    /** Dispara {@code n} chamadas ao mesmo tempo e devolve as respostas na ordem das tarefas. */
    private static List<ExtractableResponse<Response>> emParalelo(int n,
            IntFunction<Callable<ExtractableResponse<Response>>> tarefa) throws Exception {
        var largada = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(n);
        try {
            List<Future<ExtractableResponse<Response>>> futuros = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                var chamada = tarefa.apply(i);
                futuros.add(executor.submit(() -> {
                    largada.await();
                    return chamada.call();
                }));
            }
            largada.countDown();
            List<ExtractableResponse<Response>> respostas = new ArrayList<>();
            for (var f : futuros) {
                respostas.add(f.get());
            }
            return respostas;
        } finally {
            executor.shutdown();
        }
    }

    private int tentativas(String desafio) {
        return QuarkusTransaction.requiringNew().call(() ->
                em.createQuery("select d.tentativas from DesafioMfa d where d.codigo = :c", Integer.class)
                        .setParameter("c", UUID.fromString(desafio)).getSingleResult());
    }

    private long desafiosGravados(String desafio) {
        return QuarkusTransaction.requiringNew().call(() ->
                em.createQuery("select count(d) from DesafioMfa d where d.codigo = :c", Long.class)
                        .setParameter("c", UUID.fromString(desafio)).getSingleResult());
    }

    private static String codigoErrado(String certo, int deslocamento) {
        return String.format("%06d", (Integer.parseInt(certo) + deslocamento) % 1_000_000);
    }

    @Test
    void deveEmitirUmUnicoTokenQuandoDoisVerificarChegamJuntosComOCodigoCerto() throws Exception {
        var a = desafioAberto();
        relogio.exigirEncontro(2);

        var respostas = emParalelo(2, i -> () -> Api.verificarMfa(a.desafio(), a.codigo()).extract());

        var status = respostas.stream().map(ExtractableResponse::statusCode).sorted().toList();
        assertEquals(List.of(200, 401), status, "respostas: " + respostas.stream().map(r -> r.body().asString()).toList());
        var vencedora = respostas.stream().filter(r -> r.statusCode() == 200).findFirst().orElseThrow();
        var perdedora = respostas.stream().filter(r -> r.statusCode() == 401).findFirst().orElseThrow();
        assertNotNull(vencedora.path("token"));
        assertNull(perdedora.path("token"));
        assertEquals(CODIGO_INVALIDO, perdedora.path("detail"));
        assertEquals(0, desafiosGravados(a.desafio()));
        // O código já foi gasto: uma terceira tentativa com ele também é recusada.
        Api.verificarMfa(a.desafio(), a.codigo()).statusCode(401);
    }

    @Test
    void deveContarCadaTentativaErradaQuandoVariasChegamJuntas() throws Exception {
        var a = desafioAberto();
        int simultaneas = 8; // mais que delivery.mfa.tentativas-maximas (5)
        relogio.exigirEncontro(simultaneas);

        var respostas = emParalelo(simultaneas, i -> () ->
                Api.verificarMfa(a.desafio(), codigoErrado(a.codigo(), i + 1)).extract());

        respostas.forEach(r -> assertEquals(401, r.statusCode(), "corpo: " + r.body().asString()));
        // Nenhuma tentativa pode ficar sem contar: o desafio esgota em 5 e o código certo deixa de valer.
        assertEquals(5, tentativas(a.desafio()));
        Api.verificarMfa(a.desafio(), a.codigo()).statusCode(401);
        Api.post("/auth/mfa/reenviar", java.util.Map.of("desafio", a.desafio())).statusCode(401);
    }

    @Test
    void deveEnviarUmUnicoCodigoQuandoDoisReenviosChegamJuntos() throws Exception {
        var a = desafioAberto();
        relogio.avancar(Duration.ofSeconds(61));
        int antes = Api.emailsEnviadosPara(a.email());
        relogio.exigirEncontro(2);

        var respostas = emParalelo(2, i -> () ->
                Api.post("/auth/mfa/reenviar", java.util.Map.of("desafio", a.desafio())).extract());

        var status = respostas.stream().map(ExtractableResponse::statusCode).sorted().toList();
        assertEquals(List.of(200, 429), status, "respostas: " + respostas.stream().map(r -> r.body().asString()).toList());
        assertEquals(antes + 1, Api.emailsEnviadosPara(a.email()), "só o reenvio vencedor pode mandar e-mail");
        // O código do e-mail enviado é o que vale.
        Api.verificarMfa(a.desafio(), Api.codigoEnviadoPara(a.email())).statusCode(200);
        assertEquals(0, desafiosGravados(a.desafio()));
    }
}
