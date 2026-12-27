package br.com.juliherms.shared;

/** Campo de cadastro que não pode se repetir, com a mensagem que o {@code 409} devolve. */
public enum CampoDuplicado {

    EMAIL("email", "Email já cadastrado."),
    CPF("cpf", "CPF já cadastrado."),
    CNPJ("cnpj", "CNPJ já cadastrado.");

    private final String campo;
    private final String mensagem;

    CampoDuplicado(String campo, String mensagem) {
        this.campo = campo;
        this.mensagem = mensagem;
    }

    ProblemDetails.Erro erro() {
        return new ProblemDetails.Erro(campo, mensagem);
    }
}
