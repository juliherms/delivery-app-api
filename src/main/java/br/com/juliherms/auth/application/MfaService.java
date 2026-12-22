package br.com.juliherms.auth.application;

import br.com.juliherms.auth.api.DesafioResponse;
import br.com.juliherms.auth.api.LoginResponse;
import br.com.juliherms.auth.domain.DesafioMfa;
import br.com.juliherms.auth.domain.Usuario;
import br.com.juliherms.auth.infra.DesafioMfaRepository;
import br.com.juliherms.shared.NegocioException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/** Segunda etapa do login do cliente: desafio, código de acesso enviado por e-mail e verificação. */
@ApplicationScoped
public class MfaService {

    private static final Logger LOG = Logger.getLogger(MfaService.class);
    private static final String MENSAGEM_CODIGO = "Código inválido ou expirado.";

    private final DesafioMfaRepository repository;
    private final CodigoAcesso codigos;
    private final EnviadorCodigoAcesso enviador;
    private final TokenService tokens;
    private final Clock relogio;
    private final Duration validade;
    private final int tentativasMaximas;
    private final Duration intervaloReenvio;

    public MfaService(DesafioMfaRepository repository, CodigoAcesso codigos, EnviadorCodigoAcesso enviador,
            TokenService tokens, Clock relogio, @ConfigProperty(name = "delivery.mfa.validade") Duration validade,
            @ConfigProperty(name = "delivery.mfa.tentativas-maximas") int tentativasMaximas,
            @ConfigProperty(name = "delivery.mfa.intervalo-reenvio") Duration intervaloReenvio) {
        this.repository = repository;
        this.codigos = codigos;
        this.enviador = enviador;
        this.tokens = tokens;
        this.relogio = relogio;
        this.validade = validade;
        this.tentativasMaximas = tentativasMaximas;
        this.intervaloReenvio = intervaloReenvio;
    }

    /**
     * Abre um desafio para o usuário (descartando o anterior) e envia o código ao e-mail dele.
     * O envio acontece dentro da transação: se falhar, responde {@code 503} e nada é gravado (o desafio
     * anterior, se houver, continua valendo).
     */
    @Transactional
    public DesafioResponse iniciar(Usuario usuario) {
        repository.removerDoUsuario(usuario);
        String codigo = codigos.gerar();
        var desafio = new DesafioMfa(usuario, codigos.hash(codigo), OffsetDateTime.now(relogio), validade);
        repository.persist(desafio);
        enviarCodigo(usuario, codigo);
        LOG.infof("Desafio MFA criado usuario=%s desafio=%s", usuario.getCodigo(), desafio.getCodigo());
        return new DesafioResponse(desafio.getCodigo(), desafio.getExpiraEm());
    }

    /**
     * Gera um novo código para o mesmo desafio e o envia por e-mail; o código anterior deixa de valer.
     * Vale também para desafio expirado (é o caso de "o código não chegou ou venceu"), mas não para desafio
     * inexistente, concluído, esgotado ou de cliente inativado: esses devolvem a mesma resposta do verificar.
     * Se o envio falhar, responde {@code 503}: a transação é desfeita, o código anterior continua valendo e o
     * intervalo mínimo não é consumido.
     */
    @Transactional
    public DesafioResponse reenviar(UUID codigoDesafio) {
        var desafio = repository.buscarPorCodigoParaAtualizar(codigoDesafio).orElseThrow(MfaService::codigoInvalido);
        var agora = OffsetDateTime.now(relogio);
        if (!desafio.getUsuario().isAtivo() || desafio.esgotado(tentativasMaximas)) {
            LOG.infof("Reenvio MFA recusado usuario=%s desafio=%s", desafio.getUsuario().getCodigo(), desafio.getCodigo());
            throw codigoInvalido();
        }
        if (!desafio.podeReenviar(agora, intervaloReenvio)) {
            LOG.infof("Reenvio MFA antes do intervalo usuario=%s desafio=%s", desafio.getUsuario().getCodigo(),
                    desafio.getCodigo());
            throw NegocioException.muitasRequisicoes(
                    "Aguarde " + intervaloReenvio.toSeconds() + " segundos para pedir um novo código.");
        }
        String codigo = codigos.gerar();
        desafio.renovar(codigos.hash(codigo), agora, validade);
        enviarCodigo(desafio.getUsuario(), codigo);
        LOG.infof("Código MFA reenviado usuario=%s desafio=%s", desafio.getUsuario().getCodigo(), desafio.getCodigo());
        return new DesafioResponse(desafio.getCodigo(), desafio.getExpiraEm());
    }

    /**
     * O erro de código também confirma a transação, para que a tentativa errada fique registrada. O desafio é lido
     * com lock: contar a tentativa e consumir o desafio acontecem uma requisição por vez.
     */
    @Transactional(value = Transactional.TxType.REQUIRED, dontRollbackOn = NegocioException.class)
    public LoginResponse verificar(UUID codigoDesafio, String codigo) {
        var desafio = repository.buscarPorCodigoParaAtualizar(codigoDesafio).orElseThrow(MfaService::codigoInvalido);
        // Qualquer motivo de recusa devolve a mesma resposta, para não revelar qual falhou.
        if (!desafio.getUsuario().isAtivo()
                || desafio.expirado(OffsetDateTime.now(relogio))
                || desafio.esgotado(tentativasMaximas)) {
            LOG.infof("Desafio MFA recusado usuario=%s desafio=%s", desafio.getUsuario().getCodigo(), desafio.getCodigo());
            throw codigoInvalido();
        }
        if (!codigos.confere(codigo, desafio.getCodigoHash())) {
            desafio.registrarTentativaErrada();
            LOG.infof("Código MFA incorreto usuario=%s desafio=%s tentativas=%d", desafio.getUsuario().getCodigo(),
                    desafio.getCodigo(), desafio.getTentativas());
            throw codigoInvalido();
        }
        var usuario = desafio.getUsuario();
        usuario.verificarEmail();
        repository.delete(desafio);
        LOG.infof("Desafio MFA concluído usuario=%s desafio=%s", usuario.getCodigo(), desafio.getCodigo());
        return new LoginResponse(tokens.emitir(usuario), tokens.expiracaoSegundos());
    }

    /**
     * Único ponto de envio: qualquer falha do adapter vira {@code 503}, que desfaz a transação. A resposta
     * não traz detalhe interno, e o log guarda a causa sem o e-mail nem o código de acesso.
     */
    private void enviarCodigo(Usuario usuario, String codigo) {
        try {
            enviador.enviar(usuario.getEmail(), codigo, validade);
        } catch (RuntimeException e) {
            LOG.errorf("Falha ao enviar código MFA usuario=%s causa=%s: %s", usuario.getCodigo(),
                    e.getClass().getSimpleName(), ocultar(e.getMessage(), usuario.getEmail(), codigo));
            throw NegocioException.servicoIndisponivel(
                    "Não foi possível enviar o código de acesso. Tente novamente em instantes.");
        }
    }

    private static String ocultar(String mensagem, String email, String codigo) {
        if (mensagem == null) {
            return "(sem mensagem)";
        }
        return mensagem
                .replaceAll("(?i)" + java.util.regex.Pattern.quote(email), "***")
                .replace(codigo, "***");
    }

    private static NegocioException codigoInvalido() {
        return NegocioException.naoAutenticado(MENSAGEM_CODIGO);
    }
}
