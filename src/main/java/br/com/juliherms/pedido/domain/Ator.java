package br.com.juliherms.pedido.domain;

/** Quem executa uma transição de status. A posse do pedido é verificada no service; a regra de papel, no domínio. */
public enum Ator {
    CLIENTE, RESTAURANTE, ENTREGADOR, ADMIN, SISTEMA
}
