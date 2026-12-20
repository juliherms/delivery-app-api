package br.com.juliherms.pagamento;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import br.com.juliherms.pagamento.application.ProcessadorCartao;
import br.com.juliherms.pagamento.application.ProcessadorPix;
import br.com.juliherms.pagamento.domain.Bandeira;
import br.com.juliherms.pagamento.domain.FormaPagamento;
import br.com.juliherms.pagamento.domain.Pagamento;
import br.com.juliherms.pagamento.domain.ResultadoPagamento;
import br.com.juliherms.pagamento.domain.StatusPagamento;
import br.com.juliherms.shared.NegocioException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PagamentoDominioTest {

    private static final BigDecimal VALOR = new BigDecimal("116.40");

    private static Pagamento dinheiro() {
        return Pagamento.dinheiro(1L, VALOR, null);
    }

    private static Pagamento pix() {
        return Pagamento.pix(1L, VALOR, Duration.ofMinutes(15));
    }

    private static Pagamento cartao(String ultimos4) {
        return Pagamento.cartao(1L, VALOR, ultimos4, Bandeira.VISA);
    }

    // ---------- cartão: regra de teste do final 0000

    @Test
    void deveRecusarCartaoTerminadoEmZeroZeroZeroZero() {
        var resultado = new ProcessadorCartao().processar(cartao("0000"));
        assertEquals(StatusPagamento.RECUSADO, resultado.status());
        assertEquals(null, resultado.transacaoId());
    }

    @ParameterizedTest
    @CsvSource({"1111", "0001", "1000", "9999", "0010"})
    void deveAprovarQualquerOutroFinalDeCartao(String ultimos4) {
        var resultado = new ProcessadorCartao().processar(cartao(ultimos4));
        assertEquals(StatusPagamento.APROVADO, resultado.status());
        assertNotNull(resultado.transacaoId());
    }

    @Test
    void deveDeclararSuporteSoParaSuaForma() {
        assertTrue(new ProcessadorCartao().suporta(FormaPagamento.CARTAO_CREDITO));
        assertFalse(new ProcessadorCartao().suporta(FormaPagamento.PIX));
        assertFalse(new ProcessadorCartao().suporta(FormaPagamento.DINHEIRO));
        assertTrue(new ProcessadorPix().suporta(FormaPagamento.PIX));
        assertFalse(new ProcessadorPix().suporta(FormaPagamento.CARTAO_CREDITO));
        assertFalse(new ProcessadorPix().suporta(FormaPagamento.DINHEIRO));
    }

    // ---------- PIX

    @Test
    void deveGerarCodigoPixEManterOPagamentoPendente() {
        var p = pix();
        var resultado = new ProcessadorPix().processar(p);
        p.aplicar(resultado);

        assertEquals(StatusPagamento.PENDENTE, p.getStatus());
        assertNotNull(p.getCodigoPix());
        assertTrue(p.getCodigoPix().length() > 20);
        assertEquals(p.getCriadoEm().plus(Duration.ofMinutes(15)), p.getExpiraEm());
    }

    @Test
    void deveAprovarPixPendenteUmaUnicaVez() {
        var p = pix();
        p.aprovarPix("T1");
        assertEquals(StatusPagamento.APROVADO, p.getStatus());
        assertEquals("T1", p.getTransacaoId());

        var e = assertThrows(NegocioException.class, () -> p.aprovarPix("T2"));
        assertEquals(409, e.getStatus());
        assertEquals("T1", p.getTransacaoId());
    }

    @Test
    void deveExpirarPixPendenteEBarrarAprovacaoDepois() {
        var p = pix();
        p.expirar();
        assertEquals(StatusPagamento.EXPIRADO, p.getStatus());
        assertEquals(409, assertThrows(NegocioException.class, () -> p.aprovarPix("T")).getStatus());
        assertEquals(409, assertThrows(NegocioException.class, p::expirar).getStatus());
    }

    @Test
    void deveRecusarAprovarOuExpirarPagamentoQueNaoEPix() {
        assertEquals(409, assertThrows(NegocioException.class, () -> dinheiro().aprovarPix("T")).getStatus());
        assertEquals(409, assertThrows(NegocioException.class, () -> cartao("1111").aprovarPix("T")).getStatus());
        assertEquals(409, assertThrows(NegocioException.class, () -> dinheiro().expirar()).getStatus());
    }

    @Test
    void deveSaberQuandoOPrazoVenceInclusiveNoInstanteExato() {
        var p = pix();
        assertFalse(p.venceu(p.getExpiraEm().minusSeconds(1)));
        assertTrue(p.venceu(p.getExpiraEm()));
        assertTrue(p.venceu(p.getExpiraEm().plusSeconds(1)));
        assertFalse(dinheiro().venceu(OffsetDateTime.now().plusYears(1)), "dinheiro não expira");
    }

    // ---------- efeito do cancelamento do pedido no pagamento

    @Test
    void deveCancelarPendenteEEstornarAprovadoEManterOsDemais() {
        var pendente = pix();
        pendente.aoCancelarPedido();
        assertEquals(StatusPagamento.CANCELADO, pendente.getStatus());

        var dinheiroPendente = dinheiro();
        dinheiroPendente.aoCancelarPedido();
        assertEquals(StatusPagamento.CANCELADO, dinheiroPendente.getStatus());

        var aprovadoPix = pix();
        aprovadoPix.aprovarPix("T");
        aprovadoPix.aoCancelarPedido();
        assertEquals(StatusPagamento.ESTORNADO, aprovadoPix.getStatus());

        var aprovadoCartao = cartao("1111");
        aprovadoCartao.aplicar(ResultadoPagamento.aprovado("T"));
        aprovadoCartao.aoCancelarPedido();
        assertEquals(StatusPagamento.ESTORNADO, aprovadoCartao.getStatus());

        var recusado = cartao("0000");
        recusado.aplicar(ResultadoPagamento.recusado());
        recusado.aoCancelarPedido();
        assertEquals(StatusPagamento.RECUSADO, recusado.getStatus());

        var expirado = pix();
        expirado.expirar();
        expirado.aoCancelarPedido();
        assertEquals(StatusPagamento.EXPIRADO, expirado.getStatus());

        var cancelado = pix();
        cancelado.aoCancelarPedido();
        cancelado.aoCancelarPedido();
        assertEquals(StatusPagamento.CANCELADO, cancelado.getStatus(), "cancelar de novo não muda nada");
    }

    // ---------- bandeira

    @ParameterizedTest
    @CsvSource({
        "4111111111111111,VISA", "4012888888881881,VISA",
        "5555555555554444,MASTERCARD", "5105105105105100,MASTERCARD", "2221000000000009,MASTERCARD", "2720999999999996,MASTERCARD",
        "4011111111111111,ELO", "6362970000457013,ELO", "6504000000000000,ELO",
        "5099999999999999,OUTRA", "2220999999999999,OUTRA", "2721000000000000,OUTRA", "3782822463100057,OUTRA", "9999999999999999,OUTRA"
    })
    void deveDerivarABandeiraDoPrefixo(String numero, Bandeira esperada) {
        assertEquals(esperada, Bandeira.de(numero));
    }

    @Test
    void deveTratarNumeroVazioOuNuloComoOutra() {
        assertEquals(Bandeira.OUTRA, Bandeira.de(null));
        assertEquals(Bandeira.OUTRA, Bandeira.de(""));
    }
}
