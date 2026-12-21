package br.com.juliherms.entrega.api;

import jakarta.validation.constraints.Size;

/** Corpo opcional da desistência: o motivo pode faltar. */
public record DesistenciaRequest(@Size(max = 300) String motivo) {
}
