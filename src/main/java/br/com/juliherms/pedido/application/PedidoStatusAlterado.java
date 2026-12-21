package br.com.juliherms.pedido.application;

import br.com.juliherms.pedido.api.TransicaoResponse;
import br.com.juliherms.pedido.domain.StatusPedido;
import java.util.UUID;

/** Evento CDI: uma transição do pedido foi gravada. {@code versao} ordena os eventos do mesmo pedido. */
public record PedidoStatusAlterado(UUID codigo, long versao, StatusPedido statusNovo, TransicaoResponse transicao) {
}
