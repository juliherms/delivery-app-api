package br.com.juliherms.shared;

public record EnderecoResponse(String logradouro, String numero, String complemento, String bairro,
        String cidade, String uf, String cep) {

    public static EnderecoResponse de(Endereco e) {
        return new EnderecoResponse(e.getLogradouro(), e.getNumero(), e.getComplemento(), e.getBairro(),
                e.getCidade(), e.getUf(), e.getCep());
    }
}
