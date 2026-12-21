package br.com.juliherms.auth.application;

import java.time.Duration;

/** Entrega o código de acesso ao cliente. Lança exceção se o envio falhar. */
public interface EnviadorCodigoAcesso {

    void enviar(String email, String codigo, Duration validade);
}
