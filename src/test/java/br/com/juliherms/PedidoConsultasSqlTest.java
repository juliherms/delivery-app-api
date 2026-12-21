package br.com.juliherms;

import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.juliherms.support.Api;
import br.com.juliherms.support.Cenarios;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;

/** Guarda contra N+1: o número de consultas de uma listagem não pode crescer com o número de pedidos. */
@QuarkusTest
class PedidoConsultasSqlTest {

    @Inject
    SessionFactory sessionFactory;

    private long consultasDe(Runnable acao) {
        var estatisticas = sessionFactory.getStatistics();
        long antes = estatisticas.getPrepareStatementCount();
        acao.run();
        return estatisticas.getPrepareStatementCount() - antes;
    }

    @Test
    void deveManterConstanteONumeroDeConsultasDasListagensDePedidos() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        Cenarios.criar(cli, loja);
        // aquece e mede com 1 pedido
        Api.get(cli.token(), "/pedidos");
        long comUm = consultasDe(() -> Api.get(cli.token(), "/pedidos").statusCode(200));
        long restauranteComUm = consultasDe(() -> Api.get(loja.dono().token(), "/restaurantes/me/pedidos").statusCode(200));

        assertTrue(comUm > 0 && restauranteComUm > 0, "estatísticas desligadas? medição zerada: " + comUm + "/" + restauranteComUm);
        for (int i = 0; i < 9; i++) {
            // clientes diferentes: é aqui que um N+1 em cliente/usuário apareceria na visão do restaurante
            Cenarios.criar(Cenarios.cliente(), loja);
        }
        long comDez = consultasDe(() -> Api.get(cli.token(), "/pedidos").statusCode(200));
        long restauranteComDez = consultasDe(() -> Api.get(loja.dono().token(), "/restaurantes/me/pedidos").statusCode(200));

        assertTrue(comDez <= comUm, "listagem do cliente: " + comUm + " consulta(s) com 1 pedido, " + comDez + " com 10");
        assertTrue(restauranteComDez <= restauranteComUm,
                "listagem do restaurante: " + restauranteComUm + " com 1 pedido, " + restauranteComDez + " com 10");
    }

    @Test
    void deveManterConstanteONumeroDeConsultasDasListagensDeEntregas() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        var entregador = Cenarios.entregador();
        String primeiro = Cenarios.pedidoPronto(cli, loja);
        Api.enviar("POST", entregador.token(), "/entregas/" + primeiro + "/aceitar", null).statusCode(200);
        Cenarios.pedidoPronto(cli, loja);
        Api.get(entregador.token(), "/entregas/disponiveis");
        Api.get(entregador.token(), "/entregas/minhas");
        long disponiveisComUm = consultasDe(() -> Api.get(entregador.token(), "/entregas/disponiveis?size=100").statusCode(200));
        long minhasComUma = consultasDe(() -> Api.get(entregador.token(), "/entregas/minhas").statusCode(200));

        assertTrue(disponiveisComUm > 0 && minhasComUma > 0, "medição zerada: " + disponiveisComUm + "/" + minhasComUma);
        for (int i = 0; i < 6; i++) {
            Cenarios.pedidoPronto(Cenarios.cliente(), loja);
            String p = Cenarios.pedidoPronto(Cenarios.cliente(), loja);
            Api.enviar("POST", entregador.token(), "/entregas/" + p + "/aceitar", null).statusCode(200);
        }
        long disponiveisComVarios = consultasDe(() -> Api.get(entregador.token(), "/entregas/disponiveis?size=100").statusCode(200));
        long minhasComVarias = consultasDe(() -> Api.get(entregador.token(), "/entregas/minhas").statusCode(200));

        assertTrue(disponiveisComVarios <= disponiveisComUm, "disponíveis: " + disponiveisComUm + " -> " + disponiveisComVarios);
        assertTrue(minhasComVarias <= minhasComUma, "minhas: " + minhasComUma + " -> " + minhasComVarias);
    }

    @Test
    void deveManterConstanteAsConsultasQuandoCadaPedidoTemUmEntregadorDiferente() {
        var loja = Cenarios.loja();
        var cli = Cenarios.cliente();
        Api.enviar("POST", Cenarios.entregador().token(), "/entregas/" + Cenarios.pedidoPronto(cli, loja) + "/aceitar", null).statusCode(200);
        Api.get(cli.token(), "/pedidos");
        Api.get(loja.dono().token(), "/restaurantes/me/pedidos");
        long clienteComUm = consultasDe(() -> Api.get(cli.token(), "/pedidos").statusCode(200));
        long restauranteComUm = consultasDe(() -> Api.get(loja.dono().token(), "/restaurantes/me/pedidos").statusCode(200));

        for (int i = 0; i < 8; i++) {
            Api.enviar("POST", Cenarios.entregador().token(), "/entregas/" + Cenarios.pedidoPronto(cli, loja) + "/aceitar", null).statusCode(200);
        }
        long clienteComVarios = consultasDe(() -> Api.get(cli.token(), "/pedidos").statusCode(200));
        long restauranteComVarios = consultasDe(() -> Api.get(loja.dono().token(), "/restaurantes/me/pedidos").statusCode(200));

        assertTrue(clienteComVarios <= clienteComUm, "cliente: " + clienteComUm + " -> " + clienteComVarios);
        assertTrue(restauranteComVarios <= restauranteComUm, "restaurante: " + restauranteComUm + " -> " + restauranteComVarios);
    }
}
