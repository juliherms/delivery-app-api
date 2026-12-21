package br.com.juliherms.auth.api;

public record LoginResponse(String token, long expiresIn) implements RespostaLogin {
}
