package br.com.juliherms.auth.api;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record ReenviarMfaRequest(@NotNull UUID desafio) {
}
