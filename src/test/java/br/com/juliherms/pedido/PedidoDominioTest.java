package br.com.juliherms.pedido;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import br.com.juliherms.auth.domain.Perfil;
import br.com.juliherms.auth.domain.Usuario;
import br.com.juliherms.cliente.domain.Cliente;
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
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class PedidoDominioTest {

    private static final Endereco ENDERECO = new Endereco("Rua", "1", null, "Centro", "São Paulo", "SP", "01001000");

    private static Restaurante restaurante(String taxa) {
        var dono = new Usuario("Carla", "c@x.com", "hash", Perfil.RESTAURANTE);
        return new Restaurante(dono, "Pizzaria", "11222333000181", ENDERECO, new BigDecimal(taxa));
    }

    private static Produto produto(Restaurante r, String nome, String preco) {
        return new Produto(new Categoria(r, "Cat", 1), nome, null, new BigDecimal(preco), true);
    }

    private static Cliente cliente() {
        return new Cliente(new Usuario("Ana", "a@x.com", "hash", Perfil.CLIENTE), "52998224725", "11999", ENDERECO);
    }

    private static Pedido pedido(Restaurante r, ItemPedido... itens) {
        return Pedido.criar(cliente(), r, ENDERECO, FormaPagamento.DINHEIRO, List.of(itens));
    }

    private static Pedido pedidoNoStatus(StatusPedido alvo) {
        var r = restaurante("5.00");
        var p = pedido(r, ItemPedido.de(produto(r, "Pizza", "10.00"), 1, null));
        forcarStatus(p, alvo);
        return p;
    }

    /** Alguns status só são alcançáveis nas fatias seguintes; a reflexão evita um método só-de-teste no domínio. */
    private static void forcarStatus(Pedido p, StatusPedido status) {
        try {
            var campo = Pedido.class.getDeclaredField("status");
            campo.setAccessible(true);
            campo.set(p, status);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------- total e snapshot

    @Test
    void deveCalcularSubtotalETotalComTaxaDeEntrega() {
        var r = restaurante("7.50");
        var p = pedido(r,
                ItemPedido.de(produto(r, "Margherita", "42.00"), 2, "sem cebola"),
                ItemPedido.de(produto(r, "Suco", "8.30"), 3, null));

        assertEquals(new BigDecimal("84.00"), p.getItens().get(0).getSubtotal());
        assertEquals(new BigDecimal("24.90"), p.getItens().get(1).getSubtotal());
        assertEquals(new BigDecimal("108.90"), p.getSubtotal());
        assertEquals(new BigDecimal("7.50"), p.getTaxaEntrega());
        assertEquals(new BigDecimal("116.40"), p.getTotal());
    }

    @Test
    void deveNascerConfirmadoComHistoricoDeCriacao() {
        var r = restaurante("0");
        var p = pedido(r, ItemPedido.de(produto(r, "Pizza", "10.00"), 1, null));

        assertEquals(StatusPedido.CONFIRMADO, p.getStatus());
        assertEquals(1, p.getHistorico().size());
        var h = p.getHistorico().get(0);
        assertNull(h.getStatusAnterior());
        assertEquals(StatusPedido.CONFIRMADO, h.getStatusNovo());
        assertEquals(Ator.CLIENTE, h.getAlteradoPor());
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(value = FormaPagamento.class, names = {"PIX", "CARTAO_CREDITO"})
    void deveNascerAguardandoPagamentoQuandoAFormaNaoEDinheiro(FormaPagamento forma) {
        var r = restaurante("0");
        var p = Pedido.criar(cliente(), r, ENDERECO, forma, List.of(ItemPedido.de(produto(r, "Pizza", "10.00"), 1, null)));

        assertEquals(StatusPedido.AGUARDANDO_PAGAMENTO, p.getStatus());
        assertEquals(1, p.getHistorico().size());
        assertNull(p.getHistorico().get(0).getStatusAnterior());
        assertEquals(StatusPedido.AGUARDANDO_PAGAMENTO, p.getHistorico().get(0).getStatusNovo());
        assertEquals(Ator.CLIENTE, p.getHistorico().get(0).getAlteradoPor());
    }

    @Test
    void deveRegistrarOSistemaComoAutorDaConfirmacaoEDoCancelamentoPorPagamento() {
        var r = restaurante("0");
        var confirmado = Pedido.criar(cliente(), r, ENDERECO, FormaPagamento.PIX, List.of(ItemPedido.de(produto(r, "Pizza", "10.00"), 1, null)));
        confirmado.avancarPara(StatusPedido.CONFIRMADO, Ator.SISTEMA, null, null);
        assertEquals(Ator.SISTEMA, confirmado.getHistorico().get(1).getAlteradoPor());
        assertNull(confirmado.getHistorico().get(1).getAlteradoPorUsuarioId());

        var recusado = Pedido.criar(cliente(), r, ENDERECO, FormaPagamento.CARTAO_CREDITO, List.of(ItemPedido.de(produto(r, "Pizza", "10.00"), 1, null)));
        recusado.avancarPara(StatusPedido.CANCELADO, Ator.SISTEMA, null, "pagamento recusado");
        assertEquals("pagamento recusado", recusado.getHistorico().get(1).getMotivo());
    }

    @Test
    void deveManterPrecoENomeCopiadosQuandoOProdutoMudaDepois() {
        var r = restaurante("5.00");
        var produto = produto(r, "Margherita", "42.00");
        var p = pedido(r, ItemPedido.de(produto, 1, null));

        produto.atualizar(produto.getCategoria(), "Margherita Premium", null, new BigDecimal("50.00"), true);

        assertEquals("Margherita", p.getItens().get(0).getNomeProduto());
        assertEquals(new BigDecimal("42.00"), p.getItens().get(0).getPrecoUnitario());
        assertEquals(new BigDecimal("47.00"), p.getTotal());
    }

    @Test
    void deveArredondarComHalfEvenEmEscalaDois() {
        var r = restaurante("0");
        // 3 x 0.335 não ocorre com escala 2; garante que o subtotal por item é preço (escala 2) x quantidade
        var p = pedido(r, ItemPedido.de(produto(r, "A", "0.01"), 3, null));
        assertEquals(new BigDecimal("0.03"), p.getTotal());
        assertEquals(2, p.getTotal().scale());
    }

    // ---------- transições: oráculo escrito direto da tabela da spec

    private record Transicao(StatusPedido de, StatusPedido para, Ator ator) {
    }

    private static final Set<Transicao> PERMITIDAS = montarPermitidas();

    private static Set<Transicao> montarPermitidas() {
        var s = new java.util.HashSet<Transicao>();
        s.add(new Transicao(StatusPedido.CONFIRMADO, StatusPedido.EM_PREPARO, Ator.RESTAURANTE));
        s.add(new Transicao(StatusPedido.EM_PREPARO, StatusPedido.PRONTO_PARA_RETIRADA, Ator.RESTAURANTE));
        // cliente: antes do aceite
        s.add(new Transicao(StatusPedido.AGUARDANDO_PAGAMENTO, StatusPedido.CANCELADO, Ator.CLIENTE));
        s.add(new Transicao(StatusPedido.CONFIRMADO, StatusPedido.CANCELADO, Ator.CLIENTE));
        // entregador: aceite (reserva), retirada, entrega e desistência (o sistema também devolve a reserva expirada)
        s.add(new Transicao(StatusPedido.PRONTO_PARA_RETIRADA, StatusPedido.ENTREGADOR_ATRIBUIDO, Ator.ENTREGADOR));
        s.add(new Transicao(StatusPedido.ENTREGADOR_ATRIBUIDO, StatusPedido.SAIU_PARA_ENTREGA, Ator.ENTREGADOR));
        s.add(new Transicao(StatusPedido.SAIU_PARA_ENTREGA, StatusPedido.ENTREGUE, Ator.ENTREGADOR));
        s.add(new Transicao(StatusPedido.ENTREGADOR_ATRIBUIDO, StatusPedido.PRONTO_PARA_RETIRADA, Ator.ENTREGADOR));
        s.add(new Transicao(StatusPedido.ENTREGADOR_ATRIBUIDO, StatusPedido.PRONTO_PARA_RETIRADA, Ator.SISTEMA));
        // sistema: pagamento aprovado confirma; recusado ou expirado cancela
        s.add(new Transicao(StatusPedido.AGUARDANDO_PAGAMENTO, StatusPedido.CONFIRMADO, Ator.SISTEMA));
        s.add(new Transicao(StatusPedido.AGUARDANDO_PAGAMENTO, StatusPedido.CANCELADO, Ator.SISTEMA));
        // restaurante: recusa ou cancela até EM_PREPARO
        s.add(new Transicao(StatusPedido.CONFIRMADO, StatusPedido.CANCELADO, Ator.RESTAURANTE));
        s.add(new Transicao(StatusPedido.EM_PREPARO, StatusPedido.CANCELADO, Ator.RESTAURANTE));
        // admin: qualquer status que não seja final
        for (var de : StatusPedido.values()) {
            if (de != StatusPedido.ENTREGUE && de != StatusPedido.CANCELADO) {
                s.add(new Transicao(de, StatusPedido.CANCELADO, Ator.ADMIN));
            }
        }
        return s;
    }

    static Stream<Transicao> todasAsCombinacoes() {
        return Stream.of(StatusPedido.values()).flatMap(de -> Stream.of(StatusPedido.values())
                .flatMap(para -> Stream.of(Ator.values()).map(a -> new Transicao(de, para, a))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("todasAsCombinacoes")
    void deveAplicarExatamenteATabelaDeTransicoes(Transicao t) {
        var p = pedidoNoStatus(t.de());
        boolean permitida = PERMITIDAS.contains(t);

        if (permitida) {
            p.avancarPara(t.para(), t.ator(), 9L, "motivo");
            assertEquals(t.para(), p.getStatus());
            var ultimo = p.getHistorico().get(p.getHistorico().size() - 1);
            assertEquals(t.de(), ultimo.getStatusAnterior());
            assertEquals(t.para(), ultimo.getStatusNovo());
            assertEquals(t.ator(), ultimo.getAlteradoPor());
        } else {
            var e = assertThrows(NegocioException.class, () -> p.avancarPara(t.para(), t.ator(), 9L, "motivo"));
            assertEquals(409, e.getStatus());
            assertEquals(t.de(), p.getStatus(), "o status não pode mudar numa transição inválida");
            assertEquals(1, p.getHistorico().size(), "transição inválida não grava histórico");
        }
    }

    @Test
    void deveExigirMotivoAoCancelarComOStatusIntacto() {
        for (String motivo : new String[] {null, "", "   "}) {
            var p = pedidoNoStatus(StatusPedido.CONFIRMADO);
            var e = assertThrows(NegocioException.class, () -> p.avancarPara(StatusPedido.CANCELADO, Ator.CLIENTE, 1L, motivo));
            assertEquals(400, e.getStatus());
            assertEquals(StatusPedido.CONFIRMADO, p.getStatus());
        }
    }

    @Test
    void deveGuardarOMotivoENaoExigirMotivoNasOutrasTransicoes() {
        var p = pedidoNoStatus(StatusPedido.CONFIRMADO);
        p.avancarPara(StatusPedido.EM_PREPARO, Ator.RESTAURANTE, 2L, null);
        p.avancarPara(StatusPedido.CANCELADO, Ator.RESTAURANTE, 2L, "Acabou o ingrediente");

        var historico = p.getHistorico();
        assertEquals(3, historico.size());
        assertNull(historico.get(1).getMotivo());
        assertEquals("Acabou o ingrediente", historico.get(2).getMotivo());
    }
}
