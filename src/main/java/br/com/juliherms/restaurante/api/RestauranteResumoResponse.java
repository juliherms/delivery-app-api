package br.com.juliherms.restaurante.api;

import br.com.juliherms.restaurante.domain.Restaurante;
import java.math.BigDecimal;
import java.util.UUID;

/** Visão pública do restaurante, sem dados do dono. */
public record RestauranteResumoResponse(UUID codigo, String nome, String cidade, String uf,
        BigDecimal taxaEntrega, boolean aberto) {

    public static RestauranteResumoResponse de(Restaurante r) {
        return new RestauranteResumoResponse(r.getCodigo(), r.getNome(), r.getEndereco().getCidade(),
                r.getEndereco().getUf(), r.getTaxaEntrega(), r.isAberto());
    }
}
