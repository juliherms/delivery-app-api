package br.com.juliherms.cliente.api;

import br.com.juliherms.cliente.domain.Cliente;
import br.com.juliherms.shared.EnderecoResponse;
import java.util.List;
import java.util.UUID;

public record ClienteResponse(UUID codigo, String nome, String email, String cpf, String telefone,
        List<EnderecoResponse> enderecos) {

    public static ClienteResponse de(Cliente c) {
        return new ClienteResponse(c.getCodigo(), c.getUsuario().getNome(), c.getUsuario().getEmail(),
                c.getCpf(), c.getTelefone(), c.getEnderecos().stream().map(EnderecoResponse::de).toList());
    }
}
