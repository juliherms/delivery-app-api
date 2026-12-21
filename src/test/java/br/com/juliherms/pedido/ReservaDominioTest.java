package br.com.juliherms.pedido;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.juliherms.auth.domain.Perfil;
import br.com.juliherms.auth.domain.Usuario;
import br.com.juliherms.cliente.domain.Cliente;
import br.com.juliherms.entrega.domain.Entregador;
import br.com.juliherms.pagamento.domain.FormaPagamento;
import br.com.juliherms.pedido.domain.Ator;
import br.com.juliherms.pedido.domain.ItemPedido;
import br.com.juliherms.pedido.domain.Pedido;
import br.com.juliherms.pedido.domain.StatusPedido;
import br.com.juliherms.restaurante.domain.Categoria;
import br.com.juliherms.restaurante.domain.Produto;
import br.com.juliherms.restaurante.domain.Restaurante;
import br.com.juliherms.shared.Endereco;
import br.com.juliherms.shared.NegocioException;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Reserva, desistência e expiração: o vínculo com o entregador e o histórico, sem Quarkus. */
class ReservaDominioTest {

    private static final Endereco ENDERECO = new Endereco("Rua", "1", null, "Centro", "São Paulo", "SP", "01001000");

    private static Pedido pedidoPronto() {
        var dono = new Usuario("Carla", "c@x.com", "hash", Perfil.RESTAURANTE);
        var r = new Restaurante(dono, "Pizzaria", "11222333000181", ENDERECO, new BigDecimal("5.00"));
        var produto = new Produto(new Categoria(r, "Cat", 1), "Pizza", null, new BigDecimal("10.00"), true);
        var cliente = new Cliente(new Usuario("Ana", "a@x.com", "hash", Perfil.CLIENTE), "52998224725", "11999", ENDERECO);
        var p = Pedido.criar(cliente, r, ENDERECO, FormaPagamento.DINHEIRO, List.of(ItemPedido.de(produto, 1, null)));
        p.avancarPara(StatusPedido.EM_PREPARO, Ator.RESTAURANTE, 1L, null);
        p.avancarPara(StatusPedido.PRONTO_PARA_RETIRADA, Ator.RESTAURANTE, 1L, null);
        return p;
    }

    private static Entregador entregador() {
        return new Entregador(new Usuario("Bruno", "b@x.com", "hash", Perfil.ENTREGADOR), "52998224725", "Moto");
    }

    @Test
    void deveGravarEntregadorEInstanteAoReservar() {
        var p = pedidoPronto();
        var bruno = entregador();

        p.reservar(bruno);

        assertEquals(StatusPedido.ENTREGADOR_ATRIBUIDO, p.getStatus());
        assertEquals(bruno, p.getEntregador());
        assertNotNull(p.getReservadoEm());
        var ultimo = p.getHistorico().get(p.getHistorico().size() - 1);
        assertEquals(StatusPedido.PRONTO_PARA_RETIRADA, ultimo.getStatusAnterior());
        assertEquals(StatusPedido.ENTREGADOR_ATRIBUIDO, ultimo.getStatusNovo());
        assertEquals(Ator.ENTREGADOR, ultimo.getAlteradoPor());
    }

    @Test
    void naoDevePermitirReservarPedidoQueNaoEstaPronto() {
        var p = pedidoPronto();
        p.reservar(entregador());

        var e = assertThrows(NegocioException.class, () -> p.reservar(entregador()));
        assertEquals(409, e.getStatus());
        assertEquals(1, p.getHistorico().stream().filter(h -> h.getStatusNovo() == StatusPedido.ENTREGADOR_ATRIBUIDO).count());
    }

    @Test
    void deveLimparOVinculoAoDesistirEGuardarQuemEOMotivo() {
        var p = pedidoPronto();
        p.reservar(entregador());

        p.liberarReserva(Ator.ENTREGADOR, 7L, "Furou o pneu");

        assertEquals(StatusPedido.PRONTO_PARA_RETIRADA, p.getStatus());
        assertNull(p.getEntregador());
        assertNull(p.getReservadoEm());
        var ultimo = p.getHistorico().get(p.getHistorico().size() - 1);
        assertEquals(Ator.ENTREGADOR, ultimo.getAlteradoPor());
        assertEquals("Furou o pneu", ultimo.getMotivo());
    }

    @Test
    void deveLimparOVinculoNaExpiracaoPeloSistema() {
        var p = pedidoPronto();
        p.reservar(entregador());

        p.liberarReserva(Ator.SISTEMA, null, "reserva expirada");

        var ultimo = p.getHistorico().get(p.getHistorico().size() - 1);
        assertEquals(Ator.SISTEMA, ultimo.getAlteradoPor());
        assertNull(ultimo.getAlteradoPorUsuarioId());
        assertEquals("reserva expirada", ultimo.getMotivo());
        assertNull(p.getEntregador());
    }

    @Test
    void naoDeveLiberarReservaDepoisDaRetiradaNemSemReserva() {
        var semReserva = pedidoPronto();
        assertEquals(409, assertThrows(NegocioException.class,
                () -> semReserva.liberarReserva(Ator.SISTEMA, null, "x")).getStatus());

        var retirado = pedidoPronto();
        var bruno = entregador();
        retirado.reservar(bruno);
        retirado.avancarPara(StatusPedido.SAIU_PARA_ENTREGA, Ator.ENTREGADOR, 7L, null);
        assertEquals(409, assertThrows(NegocioException.class,
                () -> retirado.liberarReserva(Ator.ENTREGADOR, 7L, null)).getStatus());
        assertEquals(StatusPedido.SAIU_PARA_ENTREGA, retirado.getStatus());
        assertEquals(bruno, retirado.getEntregador(), "o vínculo não pode ser limpo se a liberação foi barrada");
    }

    @Test
    void deveManterOEntregadorEmPedidoCanceladoOuEntregue() {
        var cancelado = pedidoPronto();
        var bruno = entregador();
        cancelado.reservar(bruno);
        cancelado.avancarPara(StatusPedido.CANCELADO, Ator.ADMIN, 9L, "Restaurante bloqueado");
        assertEquals(bruno, cancelado.getEntregador());

        var entregue = pedidoPronto();
        entregue.reservar(bruno);
        entregue.avancarPara(StatusPedido.SAIU_PARA_ENTREGA, Ator.ENTREGADOR, 7L, null);
        entregue.avancarPara(StatusPedido.ENTREGUE, Ator.ENTREGADOR, 7L, null);
        assertEquals(bruno, entregue.getEntregador());
    }

    @Test
    void deveDizerQueNaoEstaAtribuidoQuandoNaoHaReservaOuOEntregadorNaoTemId() {
        var p = pedidoPronto();
        assertFalse(p.atribuidoA(1L), "sem reserva não é de ninguém");
        assertFalse(p.atribuidoA(null), "id nulo não casa com ninguém");
        p.reservar(entregador());
        assertFalse(p.atribuidoA(null), "entregador ainda sem id não pode casar com id nulo");
        assertFalse(p.atribuidoA(1L), "entregador ainda sem id não casa");
    }
}
