package br.com.juliherms.pagamento;

import static org.junit.jupiter.api.Assertions.assertFalse;

import br.com.juliherms.pedido.api.CartaoRequest;
import org.junit.jupiter.api.Test;

class CartaoRequestTest {

    @Test
    void naoDeveExporNumeroNemCvvNoToString() {
        var cartao = new CartaoRequest("4111111111111111", "12/2099", "987", "ANA CLIENTE");
        String texto = cartao.toString();
        assertFalse(texto.contains("4111"), texto);
        assertFalse(texto.contains("987"), texto);
        assertFalse(texto.contains("ANA"), texto);
    }
}
