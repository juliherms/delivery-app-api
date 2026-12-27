package br.com.juliherms.shared;

import java.util.List;
import java.util.stream.Collectors;

/** Exceção de regra de negócio, convertida em Problem Details (RFC 7807). */
public class NegocioException extends RuntimeException {

    private final int status;
    private final String titulo;
    private final transient List<ProblemDetails.Erro> erros;

    public NegocioException(int status, String titulo, String detalhe) {
        this(status, titulo, detalhe, null);
    }

    private NegocioException(int status, String titulo, String detalhe, List<ProblemDetails.Erro> erros) {
        super(detalhe);
        this.status = status;
        this.titulo = titulo;
        this.erros = erros;
    }

    /** {@code 409} de cadastro: um erro por campo repetido, na ordem recebida; o detalhe junta as mensagens. */
    public static NegocioException duplicado(List<CampoDuplicado> campos) {
        var erros = campos.stream().map(CampoDuplicado::erro).toList();
        String detalhe = erros.stream().map(ProblemDetails.Erro::mensagem).collect(Collectors.joining(" "));
        return new NegocioException(409, "Conflito", detalhe, erros);
    }

    public static NegocioException duplicado(CampoDuplicado campo) {
        return duplicado(List.of(campo));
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

    /** Erros por campo; {@code null} quando a regra não aponta um campo. */
    public List<ProblemDetails.Erro> getErros() {
        return erros;
    }
}
