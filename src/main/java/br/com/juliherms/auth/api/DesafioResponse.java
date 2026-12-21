package br.com.juliherms.auth.api;

import java.time.OffsetDateTime;
import java.util.UUID;

public record DesafioResponse(UUID desafio, OffsetDateTime expiraEm) implements RespostaLogin {
}
