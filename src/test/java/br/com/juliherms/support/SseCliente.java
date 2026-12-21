package br.com.juliherms.support;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.restassured.path.json.JsonPath;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Cliente SSE de verdade (JDK HttpClient) para os testes do acompanhamento: lê o stream em outra thread. */
public final class SseCliente implements AutoCloseable {

    public record Evento(String nome, String dados) {

        public JsonPath json() {
            return JsonPath.from(dados);
        }

        public String status() {
            return json().getString(dados.contains("statusNovo") ? "statusNovo" : "status");
        }
    }

    private final BlockingQueue<Evento> eventos = new LinkedBlockingQueue<>();
    private final CountDownLatch cabecalhos = new CountDownLatch(1);
    private final CountDownLatch fim = new CountDownLatch(1);
    private final StringBuffer bruto = new StringBuffer();
    private final AtomicInteger comentarios = new AtomicInteger();
    private volatile int statusHttp;
    private volatile String contentType;
    private volatile java.io.InputStream corpo;
    private final Thread leitor;

    private SseCliente(String url, String token) {
        leitor = new Thread(() -> ler(url, token), "sse-cliente");
        leitor.setDaemon(true);
        leitor.start();
    }

    public static SseCliente abrir(String urlBase, String caminho, String token) {
        var c = new SseCliente(urlBase + "/api/v1" + caminho, token);
        try {
            assertTrue(c.cabecalhos.await(15, TimeUnit.SECONDS), "sem resposta do servidor");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return c;
    }

    private void ler(String url, String token) {
        try {
            var req = HttpRequest.newBuilder(URI.create(url)).header("Accept", "text/event-stream");
            if (token != null) {
                req.header("Authorization", "Bearer " + token);
            }
            var resp = HttpClient.newHttpClient().send(req.build(), HttpResponse.BodyHandlers.ofInputStream());
            statusHttp = resp.statusCode();
            contentType = resp.headers().firstValue("content-type").orElse("");
            corpo = resp.body();
            cabecalhos.countDown();
            try (var in = new BufferedReader(new InputStreamReader(resp.body(), StandardCharsets.UTF_8))) {
                String nome = null;
                var dados = new StringBuilder();
                String linha;
                while ((linha = in.readLine()) != null) {
                    bruto.append(linha).append('\n');
                    if (linha.isEmpty()) {
                        if (dados.length() > 0) {
                            eventos.add(new Evento(nome, dados.toString()));
                        }
                        nome = null;
                        dados.setLength(0);
                    } else if (linha.startsWith(":")) {
                        comentarios.incrementAndGet();
                    } else if (linha.startsWith("event:")) {
                        nome = linha.substring(6).trim();
                    } else if (linha.startsWith("data:")) {
                        dados.append(linha.substring(5).trim());
                    }
                }
            }
        } catch (Exception e) {
            // conexão fechada pelo servidor ou pelo teste
        } finally {
            cabecalhos.countDown();
            fim.countDown();
        }
    }

    public int status() {
        return statusHttp;
    }

    public String contentType() {
        return contentType;
    }

    /** Próximo evento real (comentários de keep-alive são ignorados). */
    public Evento proximo() {
        try {
            var e = eventos.poll(15, TimeUnit.SECONDS);
            assertNotNull(e, "nenhum evento em 15s. Recebido até agora:\n" + bruto);
            return e;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }

    /** true se NENHUM evento chegar no prazo informado. */
    public boolean semEventoPor(long milissegundos) {
        try {
            return eventos.poll(milissegundos, TimeUnit.MILLISECONDS) == null;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    public boolean fechouEm(long segundos) {
        try {
            return fim.await(segundos, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    public int comentarios() {
        return comentarios.get();
    }

    public String bruto() {
        return bruto.toString();
    }

    @Override
    public void close() {
        try {
            if (corpo != null) {
                corpo.close();
            }
        } catch (java.io.IOException e) {
            // já fechado
        }
        leitor.interrupt();
    }
}
