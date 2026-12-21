package br.com.juliherms.auth.application;

import jakarta.enterprise.context.ApplicationScoped;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/** Gera o código de acesso e o transforma em hash (HMAC-SHA256 com segredo de configuração). */
@ApplicationScoped
public class CodigoAcesso {

    private static final String ALGORITMO = "HmacSHA256";

    private final SecureRandom aleatorio = new SecureRandom();
    private final byte[] segredo;

    public CodigoAcesso(@ConfigProperty(name = "delivery.mfa.segredo") String segredo) {
        this.segredo = segredo.getBytes(StandardCharsets.UTF_8);
    }

    /** Seis dígitos, com zeros à esquerda. */
    public String gerar() {
        return String.format("%06d", aleatorio.nextInt(1_000_000));
    }

    public String hash(String codigo) {
        try {
            var mac = Mac.getInstance(ALGORITMO);
            mac.init(new SecretKeySpec(segredo, ALGORITMO));
            return HexFormat.of().formatHex(mac.doFinal(codigo.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Não foi possível calcular o hash do código de acesso", e);
        }
    }

    /** Comparação em tempo constante. */
    public boolean confere(String codigo, String hashGuardado) {
        return MessageDigest.isEqual(
                hash(codigo).getBytes(StandardCharsets.UTF_8), hashGuardado.getBytes(StandardCharsets.UTF_8));
    }
}
