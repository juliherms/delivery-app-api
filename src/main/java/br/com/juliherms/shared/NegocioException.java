package br.com.juliherms.shared;

/** Exceção de regra de negócio, convertida em Problem Details (RFC 7807). */
public class NegocioException extends RuntimeException {

    private final int status;
    private final String titulo;

    public NegocioException(int status, String titulo, String detalhe) {
        super(detalhe);
        this.status = status;
        this.titulo = titulo;
    }

    public static NegocioException conflito(String detalhe) {
        return new NegocioException(409, "Conflito", detalhe);
    }

    public static NegocioException requisicaoInvalida(String detalhe) {
        return new NegocioException(400, "Dados inválidos", detalhe);
    }

    public static NegocioException regraViolada(String detalhe) {
        return new NegocioException(422, "Regra de negócio violada", detalhe);
    }

    public static NegocioException naoAutenticado(String detalhe) {
        return new NegocioException(401, "Não autenticado", detalhe);
    }

    public static NegocioException servicoIndisponivel(String detalhe) {
        return new NegocioException(503, "Serviço indisponível", detalhe);
    }

    public static NegocioException muitasRequisicoes(String detalhe) {
        return new NegocioException(429, "Muitas requisições", detalhe);
    }

    public static NegocioException naoEncontrado(String detalhe) {
        return new NegocioException(404, "Não encontrado", detalhe);
    }

    public int getStatus() {
        return status;
    }

    public String getTitulo() {
        return titulo;
    }
}
