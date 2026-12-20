package br.com.juliherms.entrega.api;

import br.com.juliherms.entrega.domain.Entregador;
import br.com.juliherms.shared.StatusAprovacao;
import java.util.UUID;

public record EntregadorResponse(UUID codigo, String nome, String email, String cpf, String veiculo,
        StatusAprovacao status, boolean disponivel) {

    public static EntregadorResponse de(Entregador e) {
        return new EntregadorResponse(e.getCodigo(), e.getUsuario().getNome(), e.getUsuario().getEmail(),
                e.getCpf(), e.getVeiculo(), e.getStatus(), e.isDisponivel());
    }
}
