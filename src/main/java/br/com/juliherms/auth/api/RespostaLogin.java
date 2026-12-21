package br.com.juliherms.auth.api;

/** Resposta de {@code POST /auth/login}: token direto ou, para cliente, o desafio da MFA. */
public sealed interface RespostaLogin permits LoginResponse, DesafioResponse {
}
