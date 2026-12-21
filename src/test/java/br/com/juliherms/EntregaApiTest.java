package br.com.juliherms;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertFalse;

import br.com.juliherms.support.Api;
import br.com.juliherms.support.Cenarios;
import io.quarkus.test.junit.QuarkusTest;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

@QuarkusTest
class EntregaApiTest {

    private static String entrega(String pedido, String acao) {
        return "/entregas/" + pedido + "/" + acao;
    }

    private static void aceitarERetirar(Cenarios.Ent e, String pedido) {
        Api.enviar("POST", e.token(), entrega(pedido, "aceitar"), null).statusCode(200);
        Api.enviar("POST", e.token(), entrega(pedido, "retirar"), null).statusCode(200);
    }

    // ---------- lista de disponíveis e privacidade

    @Test
    void deveListarSoProntosDoMaisAntigoParaOMaisNovoSemDadosDoCliente() {
        var lojaA = Cenarios.loja();
        var lojaB = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        String antigo = Cenarios.pedidoPronto(cli, lojaA);
        String novo = Cenarios.pedidoPronto(cli, lojaB);
        String preparando = Cenarios.criar(cli, lojaA);
        Cenarios.aceitar(lojaA, preparando);
        String confirmado = Cenarios.criar(cli, lojaA);

        var resposta = Api.get(entregador.token(), "/entregas/disponiveis?size=100").statusCode(200)
                .body("content.codigo", hasItem(antigo)).body("content.codigo", hasItem(novo))
                .body("content.codigo", not(hasItem(preparando))).body("content.codigo", not(hasItem(confirmado)))
                .body("content.findAll { it.codigo == '" + antigo + "' }[0].restaurante.nome", notNullValue())
                .body("content.findAll { it.codigo == '" + antigo + "' }[0].restaurante.endereco.logradouro", equalTo("Rua das Flores"))
                .body("content.findAll { it.codigo == '" + antigo + "' }[0].entregaBairro", equalTo("Centro"))
                .body("content.findAll { it.codigo == '" + antigo + "' }[0].entregaCidade", equalTo("São Paulo"))
                .body("content.findAll { it.codigo == '" + antigo + "' }[0].taxaEntrega", equalTo(7.5f))
                .body("content.findAll { it.codigo == '" + antigo + "' }[0].formaPagamento", equalTo("DINHEIRO"))
                .extract();

        var codigos = resposta.<java.util.List<String>>path("content.codigo");
        org.junit.jupiter.api.Assertions.assertTrue(codigos.indexOf(antigo) < codigos.indexOf(novo), "o mais antigo vem primeiro");

        // nada do cliente: nem nome, telefone, endereço completo, troco, email ou CPF
        String corpo = resposta.asString();
        assertFalse(corpo.contains("Ana Cliente"), "nome do cliente na lista");
        assertFalse(corpo.contains("11999990000"), "telefone do cliente na lista");
        assertFalse(corpo.contains("\"cliente\""), "objeto cliente na lista");
        assertFalse(corpo.contains("enderecoEntrega"), "endereço de entrega completo na lista");
        assertFalse(corpo.contains("trocoPara"), "troco na lista");
        assertFalse(corpo.contains(cli.email()) || corpo.contains(cli.cpf()), "email ou CPF do cliente na lista");
    }

    @Test
    void deveBarrarListaEAceiteDeQuemNaoEstaAptoComMensagemDizendoOMotivo() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.pedidoPronto(cli, loja);
        var pendente = Cenarios.entregadorPendente();
        var indisponivel = Cenarios.entregadorAtivo();
        var bloqueado = Cenarios.entregador();
        Api.enviar("PATCH", Api.tokenAdmin(), "/admin/entregadores/" + bloqueado.codigo() + "/status", Map.of("status", "BLOQUEADO")).statusCode(200);

        for (var e : new Cenarios.Ent[] {pendente, indisponivel, bloqueado}) {
            Api.get(e.token(), "/entregas/disponiveis").statusCode(422).contentType("application/problem+json");
            Api.enviar("POST", e.token(), entrega(pedido, "aceitar"), null).statusCode(422);
        }
        Api.get(pendente.token(), "/entregas/disponiveis").body("detail", containsString("aprovado"));
        Api.get(indisponivel.token(), "/entregas/disponiveis").body("detail", containsString("disponível"));
        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("PRONTO_PARA_RETIRADA"));
    }

    // ---------- aceitar, retirar, entregar

    @Test
    void deveAceitarERevelarEnderecoCompletoClienteETroco() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        var corpo = Cenarios.pedido(loja);
        corpo.put("trocoPara", 200);
        String pedido = Cenarios.criar(cli, corpo);
        Cenarios.aceitar(loja, pedido);
        Cenarios.pronto(loja, pedido);

        Api.enviar("POST", entregador.token(), entrega(pedido, "aceitar"), null).statusCode(200)
                .body("codigo", equalTo(pedido)).body("status", equalTo("ENTREGADOR_ATRIBUIDO"))
                .body("enderecoEntrega.logradouro", equalTo("Rua das Flores")).body("enderecoEntrega.numero", equalTo("100"))
                .body("cliente.nome", equalTo("Ana Cliente")).body("cliente.telefone", equalTo("11999990000"))
                .body("trocoPara", equalTo(200.0f)).body("total", equalTo(116.4f)).body("formaPagamento", equalTo("DINHEIRO"))
                .body("restaurante.endereco.cidade", equalTo("São Paulo")).body("reservadoEm", notNullValue())
                .body("historico.statusNovo", contains("CONFIRMADO", "EM_PREPARO", "PRONTO_PARA_RETIRADA", "ENTREGADOR_ATRIBUIDO"))
                .body("historico[-1].alteradoPor", equalTo("ENTREGADOR"))
                .body("$", not(hasKey("cpf")));
        // sai da lista de disponíveis
        Api.get(entregador.token(), "/entregas/disponiveis?size=100").body("content.codigo", not(hasItem(pedido)));
    }

    @Test
    void deveRetirarEEntregarMarcandoODinheiroComoPago() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        String pedido = Cenarios.pedidoPronto(cli, loja);

        Api.enviar("POST", entregador.token(), entrega(pedido, "aceitar"), null).statusCode(200);
        Api.get(cli.token(), "/pedidos/" + pedido).body("pagamento.status", equalTo("PENDENTE"));
        Api.enviar("POST", entregador.token(), entrega(pedido, "retirar"), null).statusCode(200)
                .body("status", equalTo("SAIU_PARA_ENTREGA"));
        Api.get(cli.token(), "/pedidos/" + pedido).body("pagamento.status", equalTo("PENDENTE"));
        Api.enviar("POST", entregador.token(), entrega(pedido, "entregue"), null).statusCode(200)
                .body("status", equalTo("ENTREGUE"));

        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("ENTREGUE")).body("pagamento.status", equalTo("PAGO"));
        Api.get(cli.token(), "/pedidos/" + pedido + "/status")
                .body("historico.statusNovo", contains("CONFIRMADO", "EM_PREPARO", "PRONTO_PARA_RETIRADA",
                        "ENTREGADOR_ATRIBUIDO", "SAIU_PARA_ENTREGA", "ENTREGUE"))
                .body("historico.alteradoPor", contains("CLIENTE", "RESTAURANTE", "RESTAURANTE", "ENTREGADOR", "ENTREGADOR", "ENTREGADOR"));
    }

    @Test
    void deveManterOPagamentoAprovadoQuandoAEntregaEDeCartaoOuPix() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        String pedido = Cenarios.criar(cli, Cenarios.pedidoCartao(loja, Cenarios.CARTAO_APROVADO));
        Cenarios.aceitar(loja, pedido);
        Cenarios.pronto(loja, pedido);

        aceitarERetirar(entregador, pedido);
        Api.enviar("POST", entregador.token(), entrega(pedido, "entregue"), null).statusCode(200);

        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("ENTREGUE")).body("pagamento.status", equalTo("APROVADO"));
    }

    @Test
    void deveDeixarOMesmoEntregadorAceitarVariasEntregasSemLimite() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        String p1 = Cenarios.pedidoPronto(cli, loja);
        String p2 = Cenarios.pedidoPronto(cli, loja);
        String p3 = Cenarios.pedidoPronto(cli, loja);

        for (String p : new String[] {p1, p2, p3}) {
            Api.enviar("POST", entregador.token(), entrega(p, "aceitar"), null).statusCode(200);
        }
        Api.get(entregador.token(), "/entregas/minhas").body("content.codigo", hasItem(p1)).body("content.codigo", hasItem(p2))
                .body("content.codigo", hasItem(p3));
    }

    @Test
    void deveRetornar404OuConflitoNosCasosDeAceiteInvalido() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        String emPreparo = Cenarios.criar(cli, loja);
        Cenarios.aceitar(loja, emPreparo);
        String confirmado = Cenarios.criar(cli, loja);
        String pronto = Cenarios.pedidoPronto(cli, loja);
        Api.enviar("POST", entregador.token(), entrega(pronto, "aceitar"), null).statusCode(200);

        Api.enviar("POST", entregador.token(), entrega(emPreparo, "aceitar"), null).statusCode(409);
        Api.enviar("POST", entregador.token(), entrega(confirmado, "aceitar"), null).statusCode(409);
        Api.enviar("POST", entregador.token(), entrega(pronto, "aceitar"), null).statusCode(409);
        Api.enviar("POST", entregador.token(), entrega(UUID.randomUUID().toString(), "aceitar"), null).statusCode(404);
        Api.enviar("POST", entregador.token(), entrega("nao-e-uuid", "aceitar"), null).statusCode(404);
        Api.get(cli.token(), "/pedidos/" + emPreparo).body("status", equalTo("EM_PREPARO"));
    }

    @Test
    void deveBarrarEntregueSemRetirarERetirarDuasVezes() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        String pedido = Cenarios.pedidoPronto(cli, loja);

        Api.enviar("POST", entregador.token(), entrega(pedido, "aceitar"), null).statusCode(200);
        Api.enviar("POST", entregador.token(), entrega(pedido, "entregue"), null).statusCode(409);
        Api.enviar("POST", entregador.token(), entrega(pedido, "retirar"), null).statusCode(200);
        Api.enviar("POST", entregador.token(), entrega(pedido, "retirar"), null).statusCode(409);
        Api.enviar("POST", entregador.token(), entrega(pedido, "entregue"), null).statusCode(200);
        Api.enviar("POST", entregador.token(), entrega(pedido, "entregue"), null).statusCode(409);
        Api.enviar("POST", entregador.token(), entrega(pedido, "aceitar"), null).statusCode(409);
        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("ENTREGUE")).body("pagamento.status", equalTo("PAGO"));
    }

    @Test
    void deveEsconderOPedidoDeOutroEntregadorRetornando404() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var dono = Cenarios.entregador();
        var outro = Cenarios.entregador();
        String pedido = Cenarios.pedidoPronto(cli, loja);
        Api.enviar("POST", dono.token(), entrega(pedido, "aceitar"), null).statusCode(200);

        for (String acao : new String[] {"retirar", "entregue", "desistir"}) {
            Api.enviar("POST", outro.token(), entrega(pedido, acao), null).statusCode(404);
        }
        Api.get(outro.token(), "/entregas/" + pedido).statusCode(404);
        Api.get(outro.token(), "/entregas/minhas").body("content.codigo", not(hasItem(pedido)));
        Api.get(dono.token(), "/entregas/" + pedido).statusCode(200).body("status", equalTo("ENTREGADOR_ATRIBUIDO"));
        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("ENTREGADOR_ATRIBUIDO"));
    }

    // ---------- desistência

    @Test
    void deveDevolverOPedidoAListaQuandoOEntregadorDesisteComEmSemMotivo() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var primeiro = Cenarios.entregador();
        var segundo = Cenarios.entregador();
        String pedido = Cenarios.pedidoPronto(cli, loja);

        Api.enviar("POST", primeiro.token(), entrega(pedido, "aceitar"), null).statusCode(200);
        Api.enviar("POST", primeiro.token(), entrega(pedido, "desistir"), Map.of("motivo", "Furou o pneu")).statusCode(200)
                .body("status", equalTo("PRONTO_PARA_RETIRADA")).body("reservadoEm", nullValue())
                .body("historico[-1].alteradoPor", equalTo("ENTREGADOR")).body("historico[-1].motivo", equalTo("Furou o pneu"));
        Api.get(segundo.token(), "/entregas/disponiveis?size=100").body("content.codigo", hasItem(pedido));
        Api.get(primeiro.token(), "/entregas/minhas").body("content.codigo", not(hasItem(pedido)));
        Api.get(cli.token(), "/pedidos/" + pedido).body("$", not(hasKey("entregador")));

        // outro aceita em seguida e desiste sem motivo (corpo ausente)
        Api.enviar("POST", segundo.token(), entrega(pedido, "aceitar"), null).statusCode(200);
        Api.enviar("POST", segundo.token(), entrega(pedido, "desistir"), null).statusCode(200)
                .body("historico[-1].motivo", nullValue());
        Api.get(cli.token(), "/pedidos/" + pedido + "/status")
                .body("historico.statusNovo", contains("CONFIRMADO", "EM_PREPARO", "PRONTO_PARA_RETIRADA",
                        "ENTREGADOR_ATRIBUIDO", "PRONTO_PARA_RETIRADA", "ENTREGADOR_ATRIBUIDO", "PRONTO_PARA_RETIRADA"));
    }

    @Test
    void deveBarrarADesistenciaDepoisDaRetiradaEMotivoLongo() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        String pedido = Cenarios.pedidoPronto(cli, loja);
        Api.enviar("POST", entregador.token(), entrega(pedido, "aceitar"), null).statusCode(200);

        Api.enviar("POST", entregador.token(), entrega(pedido, "desistir"), Map.of("motivo", "x".repeat(301))).statusCode(400)
                .body("errors.campo", hasItem("motivo"));
        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("ENTREGADOR_ATRIBUIDO"));

        Api.enviar("POST", entregador.token(), entrega(pedido, "retirar"), null).statusCode(200);
        Api.enviar("POST", entregador.token(), entrega(pedido, "desistir"), null).statusCode(409);
        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("SAIU_PARA_ENTREGA"));
    }

    @Test
    void deveNovoAceiteTrocarOEntregadorEManterTodoOHistorico() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var primeiro = Cenarios.entregador();
        var segundo = Cenarios.entregador();
        String pedido = Cenarios.pedidoPronto(cli, loja);
        Api.enviar("POST", primeiro.token(), entrega(pedido, "aceitar"), null).statusCode(200);
        Api.enviar("POST", primeiro.token(), entrega(pedido, "desistir"), null).statusCode(200);
        Api.enviar("POST", segundo.token(), entrega(pedido, "aceitar"), null).statusCode(200);

        Api.get(segundo.token(), "/entregas/minhas").body("content.codigo", hasItem(pedido));
        Api.get(primeiro.token(), "/entregas/minhas").body("content.codigo", not(hasItem(pedido)));
        Api.enviar("POST", primeiro.token(), entrega(pedido, "retirar"), null).statusCode(404);
        Api.enviar("POST", segundo.token(), entrega(pedido, "retirar"), null).statusCode(200);
    }

    // ---------- cancelamentos durante a entrega

    @Test
    void deveManterACanceladaEmMinhasEOPagamentoCoerenteQuandoOAdminCancela() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        String dinheiro = Cenarios.pedidoPronto(cli, loja);
        String cartao = Cenarios.criar(cli, Cenarios.pedidoCartao(loja, Cenarios.CARTAO_APROVADO));
        Cenarios.aceitar(loja, cartao);
        Cenarios.pronto(loja, cartao);
        Api.enviar("POST", entregador.token(), entrega(dinheiro, "aceitar"), null).statusCode(200);
        aceitarERetirar(entregador, cartao);

        Api.enviar("POST", Api.tokenAdmin(), "/admin/pedidos/" + dinheiro + "/cancelar", Cenarios.motivo("Restaurante bloqueado")).statusCode(200)
                .body("pagamento.status", equalTo("CANCELADO"));
        Api.enviar("POST", Api.tokenAdmin(), "/admin/pedidos/" + cartao + "/cancelar", Cenarios.motivo("Acidente")).statusCode(200)
                .body("pagamento.status", equalTo("ESTORNADO"));

        Api.get(entregador.token(), "/entregas/minhas?status=CANCELADO").body("content.codigo", hasItem(dinheiro))
                .body("content.codigo", hasItem(cartao)).body("content.status", everyItem(equalTo("CANCELADO")));
        // com o pedido cancelado, retirar ou entregar não é mais possível
        Api.enviar("POST", entregador.token(), entrega(dinheiro, "retirar"), null).statusCode(409);
        Api.enviar("POST", entregador.token(), entrega(cartao, "entregue"), null).statusCode(409);
    }

    @Test
    void naoDeveCancelarPedidoEntregueNemMudarOPagamentoPago() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        String pedido = Cenarios.pedidoPronto(cli, loja);
        aceitarERetirar(entregador, pedido);
        Api.enviar("POST", entregador.token(), entrega(pedido, "entregue"), null).statusCode(200);

        Api.enviar("POST", Api.tokenAdmin(), "/admin/pedidos/" + pedido + "/cancelar", Cenarios.motivo("tarde")).statusCode(409);
        Api.enviar("POST", cli.token(), "/pedidos/" + pedido + "/cancelar", Cenarios.motivo("tarde")).statusCode(409);
        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("ENTREGUE")).body("pagamento.status", equalTo("PAGO"));
    }

    @Test
    void deveDeixarOEntregadorBloqueadoConcluirAsEntregasQueJaReservou() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        String p1 = Cenarios.pedidoPronto(cli, loja);
        String p2 = Cenarios.pedidoPronto(cli, loja);
        String p3 = Cenarios.pedidoPronto(cli, loja);
        Api.enviar("POST", entregador.token(), entrega(p1, "aceitar"), null).statusCode(200);
        Api.enviar("POST", entregador.token(), entrega(p2, "aceitar"), null).statusCode(200);

        Api.enviar("PATCH", Api.tokenAdmin(), "/admin/entregadores/" + entregador.codigo() + "/status", Map.of("status", "BLOQUEADO")).statusCode(200);

        Api.enviar("POST", entregador.token(), entrega(p1, "retirar"), null).statusCode(200);
        Api.enviar("POST", entregador.token(), entrega(p1, "entregue"), null).statusCode(200);
        Api.enviar("POST", entregador.token(), entrega(p2, "desistir"), null).statusCode(200);
        Api.enviar("POST", entregador.token(), entrega(p3, "aceitar"), null).statusCode(422);
        Api.get(cli.token(), "/pedidos/" + p1).body("status", equalTo("ENTREGUE")).body("pagamento.status", equalTo("PAGO"));
        Api.get(cli.token(), "/pedidos/" + p3).body("status", equalTo("PRONTO_PARA_RETIRADA"));
    }

    // ---------- quem vê o entregador

    @Test
    void deveMostrarAoClienteEAoRestauranteSoNomeEVeiculoDoEntregadorAposAAtribuicao() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        String pedido = Cenarios.pedidoPronto(cli, loja);

        Api.get(cli.token(), "/pedidos/" + pedido).body("$", not(hasKey("entregador")));
        Api.get(cli.token(), "/pedidos/" + pedido + "/status").body("$", not(hasKey("entregador")));

        Api.enviar("POST", entregador.token(), entrega(pedido, "aceitar"), null).statusCode(200);

        var detalhe = Api.get(cli.token(), "/pedidos/" + pedido).body("entregador.nome", equalTo("Bruno Entregador"))
                .body("entregador.veiculo", equalTo("Moto")).extract().asString();
        var status = Api.get(cli.token(), "/pedidos/" + pedido + "/status").body("entregador.nome", equalTo("Bruno Entregador"))
                .body("entregador.veiculo", equalTo("Moto")).extract().asString();
        var restaurante = Api.get(loja.dono().token(), "/restaurantes/me/pedidos/" + pedido)
                .body("entregador.nome", equalTo("Bruno Entregador")).body("entregador.veiculo", equalTo("Moto")).extract().asString();

        for (String corpo : new String[] {detalhe, status, restaurante}) {
            assertFalse(corpo.contains(entregador.cpf()), "CPF do entregador vazou");
            assertFalse(corpo.contains(entregador.email()), "email do entregador vazou");
            assertFalse(corpo.contains("telefone\":\"" + "11888"), "telefone do entregador vazou");
        }
        Api.get(cli.token(), "/pedidos/" + pedido).body("entregador", not(hasKey("cpf"))).body("entregador", not(hasKey("email")))
                .body("entregador", not(hasKey("telefone"))).body("entregador", not(hasKey("codigo")));
    }

    // ---------- minhas

    @Test
    void deveListarMinhasEntregasDoMaisNovoParaOMaisAntigoComFiltroEPaginacao() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        String p1 = Cenarios.pedidoPronto(cli, loja);
        String p2 = Cenarios.pedidoPronto(cli, loja);
        String p3 = Cenarios.pedidoPronto(cli, loja);
        for (String p : new String[] {p1, p2, p3}) {
            Api.enviar("POST", entregador.token(), entrega(p, "aceitar"), null).statusCode(200);
        }
        Api.enviar("POST", entregador.token(), entrega(p1, "retirar"), null).statusCode(200);

        Api.get(entregador.token(), "/entregas/minhas").statusCode(200).body("content.codigo", contains(p3, p2, p1))
                .body("totalElements", equalTo(3)).body("page", equalTo(0)).body("size", equalTo(20))
                .body("content[0].cliente.nome", equalTo("Ana Cliente")).body("content[0]", not(hasKey("historico")));
        Api.get(entregador.token(), "/entregas/minhas?status=SAIU_PARA_ENTREGA").body("content.codigo", contains(p1));
        Api.get(entregador.token(), "/entregas/minhas?size=2&page=1").body("content.codigo", contains(p1)).body("content", hasSize(1));
        Api.get(entregador.token(), "/entregas/minhas?size=500").statusCode(400).body("errors.campo", hasItem("size"));
        Api.get(entregador.token(), "/entregas/disponiveis?size=0").statusCode(400);
    }

    // ---------- autenticação e perfil

    @Test
    void deveExigirTokenEPerfilEntregadorEmTodasAsRotas() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        String pedido = Cenarios.pedidoPronto(cli, loja);

        for (String caminho : new String[] {"/entregas/disponiveis", "/entregas/minhas", "/entregas/" + pedido}) {
            Api.get(null, caminho).statusCode(401);
            Api.get(cli.token(), caminho).statusCode(403);
            Api.get(loja.dono().token(), caminho).statusCode(403);
            Api.get(Api.tokenAdmin(), caminho).statusCode(403);
        }
        for (String acao : new String[] {"aceitar", "retirar", "entregue", "desistir"}) {
            Api.enviar("POST", null, entrega(pedido, acao), null).statusCode(401);
            Api.enviar("POST", cli.token(), entrega(pedido, acao), null).statusCode(403);
            Api.enviar("POST", loja.dono().token(), entrega(pedido, acao), null).statusCode(403);
            Api.enviar("POST", Api.tokenAdmin(), entrega(pedido, acao), null).statusCode(403);
        }
        Api.get(cli.token(), "/pedidos/" + pedido).body("status", equalTo("PRONTO_PARA_RETIRADA"));
    }
}
