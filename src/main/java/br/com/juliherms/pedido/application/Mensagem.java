package br.com.juliherms.pedido.application;

import br.com.juliherms.pedido.api.EstadoAtualResponse;
import br.com.juliherms.pedido.api.TransicaoResponse;

/** O que trafega no stream de acompanhamento. */
public sealed interface Mensagem {

    record Estado(EstadoAtualResponse dados) implements Mensagem {
    }

    record Transicao(TransicaoResponse dados) implements Mensagem {
    }

    /** Comentário SSE, sem dados. */
    enum KeepAlive implements Mensagem {
        INSTANCIA
    }
}
