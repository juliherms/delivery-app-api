package br.com.juliherms.support;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Cenários prontos para os testes de pedido. */
public final class Cenarios {

    private Cenarios() {
    }

    /** Cliente cadastrado e logado, com os dados necessários para checar privacidade. */
    public record Cli(String token, String email, String cpf) {
    }

    /** Restaurante ATIVO e aberto, com uma Margherita (42,00), um Suco (8,30) e taxa de entrega 7,50. */
    public record Loja(Api.Rest dono, String categoria, String margherita, String suco) {
    }

    public static Cli cliente() {
        String email = Dados.email();
        String cpf = Dados.cpf();
        Api.post("/clientes", Dados.cliente(email, cpf)).statusCode(201);
        return new Cli(Api.tokenDe(email, Dados.SENHA), email, cpf);
    }

    /** Entregador cadastrado e logado (o status e a disponibilidade dependem do método usado). */
    public record Ent(String token, String codigo, String email, String cpf) {
    }

    /** Entregador recém-cadastrado: PENDENTE_APROVACAO e indisponível. */
    public static Ent entregadorPendente() {
        String email = Dados.email();
        String cpf = Dados.cpf();
        String codigo = Api.post("/entregadores", Dados.entregador(email, cpf)).statusCode(201).extract().path("codigo");
        return new Ent(Api.tokenDe(email, Dados.SENHA), codigo, email, cpf);
    }

    /** Entregador aprovado pelo Admin, ainda indisponível. */
    public static Ent entregadorAtivo() {
        var e = entregadorPendente();
        Api.enviar("PATCH", Api.tokenAdmin(), "/admin/entregadores/" + e.codigo() + "/status", Map.of("status", "ATIVO")).statusCode(200);
        return e;
    }

    /** Entregador aprovado e com a disponibilidade ligada: pronto para aceitar. */
    public static Ent entregador() {
        var e = entregadorAtivo();
        Api.enviar("PATCH", e.token(), "/entregadores/me/disponibilidade", Map.of("disponivel", true)).statusCode(200);
        return e;
    }

    /** Pedido em dinheiro criado, aceito e marcado como pronto para retirada. */
    public static String pedidoPronto(Cli cliente, Loja loja) {
        String pedido = criar(cliente, loja);
        aceitar(loja, pedido);
        pronto(loja, pedido);
        return pedido;
    }

    public static Loja loja() {
        var dono = Api.restauranteAtivo();
        Api.enviar("PATCH", dono.token(), "/restaurantes/me/abertura", Map.of("aberto", true)).statusCode(200);
        String categoria = Api.criarCategoria(dono, "Pizzas", 1);
        String margherita = Api.criarProduto(dono, "Margherita", "42.00", categoria, null);
        String suco = Api.criarProduto(dono, "Suco", "8.30", categoria, null);
        return new Loja(dono, categoria, margherita, suco);
    }

    public static Map<String, Object> item(String produto, int quantidade, String observacao) {
        var m = new HashMap<String, Object>();
        m.put("produtoCodigo", produto);
        m.put("quantidade", quantidade);
        if (observacao != null) {
            m.put("observacao", observacao);
        }
        return m;
    }

    /** Pedido em dinheiro com 2 Margheritas e 3 Sucos: subtotal 108,90, taxa 7,50, total 116,40. */
    public static Map<String, Object> pedido(Loja loja) {
        return pedido(loja.dono().codigo(), "DINHEIRO", List.of(item(loja.margherita(), 2, "sem cebola"), item(loja.suco(), 3, null)));
    }

    public static Map<String, Object> pedido(String restaurante, String forma, List<Map<String, Object>> itens) {
        var m = new HashMap<String, Object>();
        m.put("restauranteCodigo", restaurante);
        m.put("formaPagamento", forma);
        m.put("itens", new ArrayList<>(itens));
        return m;
    }

    public static final String CARTAO_APROVADO = "4111111111111111";
    public static final String CARTAO_RECUSADO = "5555555555550000";

    public static Map<String, Object> cartao(String numero) {
        var m = new HashMap<String, Object>();
        m.put("numero", numero);
        m.put("validade", "12/" + (java.time.Year.now().getValue() + 2));
        m.put("cvv", "123");
        m.put("titular", "ANA CLIENTE");
        return m;
    }

    /** Pedido PIX: 2 Margheritas e 3 Sucos (total 116,40). */
    public static Map<String, Object> pedidoPix(Loja loja) {
        return pedido(loja.dono().codigo(), "PIX", List.of(item(loja.margherita(), 2, "sem cebola"), item(loja.suco(), 3, null)));
    }

    public static Map<String, Object> pedidoCartao(Loja loja, String numero) {
        var m = pedido(loja.dono().codigo(), "CARTAO_CREDITO", List.of(item(loja.margherita(), 2, "sem cebola"), item(loja.suco(), 3, null)));
        m.put("cartao", cartao(numero));
        return m;
    }

    /** Cria o pedido e devolve o código. */
    public static String criar(Cli cliente, Map<String, Object> corpo) {
        return Api.enviar("POST", cliente.token(), "/pedidos", corpo).statusCode(201).extract().path("codigo");
    }

    public static String criar(Cli cliente, Loja loja) {
        return criar(cliente, pedido(loja));
    }

    public static void aceitar(Loja loja, String pedido) {
        Api.enviar("POST", loja.dono().token(), "/restaurantes/me/pedidos/" + pedido + "/aceitar", null).statusCode(200);
    }

    public static void pronto(Loja loja, String pedido) {
        Api.enviar("POST", loja.dono().token(), "/restaurantes/me/pedidos/" + pedido + "/pronto", null).statusCode(200);
    }

    public static Map<String, String> motivo(String texto) {
        return Map.of("motivo", texto);
    }
}
