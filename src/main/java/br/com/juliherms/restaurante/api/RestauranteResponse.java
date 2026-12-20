package br.com.juliherms.restaurante.api;

import br.com.juliherms.restaurante.domain.Restaurante;
import br.com.juliherms.shared.EnderecoResponse;
import br.com.juliherms.shared.StatusAprovacao;
import java.math.BigDecimal;
import java.util.UUID;

public record RestauranteResponse(UUID codigo, String nome, String cnpj, EnderecoResponse endereco,
        BigDecimal taxaEntrega, StatusAprovacao status, boolean aberto, String emailResponsavel) {

    public static RestauranteResponse de(Restaurante r) {
        return new RestauranteResponse(r.getCodigo(), r.getNome(), r.getCnpj(), EnderecoResponse.de(r.getEndereco()),
                r.getTaxaEntrega(), r.getStatus(), r.isAberto(), r.getUsuario().getEmail());
    }
}
