package br.com.juliherms.pedido;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.juliherms.auth.domain.Perfil;
import br.com.juliherms.auth.domain.Usuario;
import br.com.juliherms.entrega.domain.Entregador;
import br.com.juliherms.pagamento.domain.Pagamento;
import br.com.juliherms.pagamento.domain.ResultadoPagamento;
import br.com.juliherms.pagamento.domain.StatusPagamento;
import br.com.juliherms.shared.NegocioException;
import br.com.juliherms.shared.StatusAprovacao;
import java.math.BigDecimal;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class EntregadorDominioTest {

    private static Entregador novo() {
        return new Entregador(new Usuario("Bruno", "b@x.com", "hash", Perfil.ENTREGADOR), "52998224725", "Moto");
    }

    private static Entregador ativo() {
        var e = novo();
        e.alterarStatus(StatusAprovacao.ATIVO);
        return e;
    }

    @Test
    void deveNascerPendenteEIndisponivel() {
        var e = novo();
        assertEquals(StatusAprovacao.PENDENTE_APROVACAO, e.getStatus());
        assertFalse(e.isDisponivel());
    }

    @Test
    void deveAprovarBloquearEReativarMasNuncaVoltarAPendente() {
        var e = novo();
        e.alterarStatus(StatusAprovacao.ATIVO);
        e.alterarStatus(StatusAprovacao.BLOQUEADO);
        e.alterarStatus(StatusAprovacao.ATIVO);
        assertEquals(StatusAprovacao.ATIVO, e.getStatus());

        assertEquals(409, assertThrows(NegocioException.class, () -> e.alterarStatus(StatusAprovacao.PENDENTE_APROVACAO)).getStatus());
        assertEquals(409, assertThrows(NegocioException.class, () -> e.alterarStatus(StatusAprovacao.ATIVO)).getStatus());
        assertEquals(StatusAprovacao.ATIVO, e.getStatus());
    }

    @Test
    void deveDesligarADisponibilidadeAoBloquear() {
        var e = ativo();
        e.alterarDisponibilidade(true);
        assertTrue(e.isDisponivel());

        e.alterarStatus(StatusAprovacao.BLOQUEADO);
        assertFalse(e.isDisponivel());

        e.alterarStatus(StatusAprovacao.ATIVO);
        assertFalse(e.isDisponivel(), "reativar não religa a disponibilidade sozinho");
    }

    @Test
    void soEntregadorAtivoAlteraADisponibilidade() {
        var pendente = novo();
        assertEquals(422, assertThrows(NegocioException.class, () -> pendente.alterarDisponibilidade(true)).getStatus());
        assertFalse(pendente.isDisponivel());

        var bloqueado = ativo();
        bloqueado.alterarStatus(StatusAprovacao.BLOQUEADO);
        assertEquals(422, assertThrows(NegocioException.class, () -> bloqueado.alterarDisponibilidade(true)).getStatus());
        assertEquals(422, assertThrows(NegocioException.class, () -> bloqueado.alterarDisponibilidade(false)).getStatus());

        var ativo = ativo();
        ativo.alterarDisponibilidade(true);
        assertTrue(ativo.isDisponivel());
        ativo.alterarDisponibilidade(false);
        assertFalse(ativo.isDisponivel());
    }

    @Test
    void deveExigirAprovadoEDisponivelParaListarEAceitar() {
        var pendente = novo();
        assertTrue(assertThrows(NegocioException.class, pendente::exigirApto).getMessage().contains("aprovado"));

        var indisponivel = ativo();
        var e = assertThrows(NegocioException.class, indisponivel::exigirApto);
        assertEquals(422, e.getStatus());
        assertTrue(e.getMessage().contains("disponível"), e.getMessage());

        var apto = ativo();
        apto.alterarDisponibilidade(true);
        assertDoesNotThrow(apto::exigirApto);
    }

    // ---------- PAGO do dinheiro

    @Test
    void deveMarcarDinheiroPendenteComoPagoNaEntrega() {
        var dinheiro = Pagamento.dinheiro(1L, new BigDecimal("50.00"), null);
        dinheiro.aoEntregarPedido();
        assertEquals(StatusPagamento.PAGO, dinheiro.getStatus());
    }

    @Test
    void naoDeveMudarPixNemCartaoNemDinheiroCanceladoNaEntrega() {
        var pix = Pagamento.pix(1L, new BigDecimal("50.00"), Duration.ofMinutes(15));
        pix.aprovarPix("T");
        pix.aoEntregarPedido();
        assertEquals(StatusPagamento.APROVADO, pix.getStatus());

        var cartao = Pagamento.cartao(1L, new BigDecimal("50.00"), "1111", br.com.juliherms.pagamento.domain.Bandeira.VISA);
        cartao.aplicar(ResultadoPagamento.aprovado("T"));
        cartao.aoEntregarPedido();
        assertEquals(StatusPagamento.APROVADO, cartao.getStatus());

        var cancelado = Pagamento.dinheiro(1L, new BigDecimal("50.00"), null);
        cancelado.aoCancelarPedido();
        cancelado.aoEntregarPedido();
        assertEquals(StatusPagamento.CANCELADO, cancelado.getStatus());
    }

    @Test
    void naoDeveEstornarNemCancelarDinheiroJaPago() {
        var dinheiro = Pagamento.dinheiro(1L, new BigDecimal("50.00"), null);
        dinheiro.aoEntregarPedido();
        dinheiro.aoCancelarPedido();
        assertEquals(StatusPagamento.PAGO, dinheiro.getStatus());
    }
}
