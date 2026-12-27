package br.com.juliherms.shared;

import java.util.Locale;
import java.util.regex.Pattern;

/** Utilitários para CPF e CNPJ (validação pelos dígitos verificadores e normalização). */
public final class Documentos {

    /** O espaço só passa nas pontas. Quantificadores possessivos: sem retrocesso, o tempo cresce linearmente. */
    private static final Pattern CARACTERES_DE_CNPJ = Pattern.compile(" *+[A-Za-z0-9./-]*+ *+");
    /** 12 posições alfanuméricas e 2 dígitos verificadores. */
    private static final Pattern FORMATO_DE_CNPJ = Pattern.compile("[A-Z0-9]{12}[0-9]{2}");

    private Documentos() {
    }

    public static String somenteDigitos(String valor) {
        return valor == null ? null : valor.replaceAll("\\D", "");
    }

    /**
     * CNPJ sem máscara e em maiúsculas, ou {@code null} se houver caractere indevido. A entrada é estrita: letras
     * {@code A-Z} (maiúsculas ou minúsculas), dígitos, {@code . / -} e espaços nas pontas. Os caracteres são
     * conferidos antes da conversão porque alguns fora de {@code A-Z} viram letra ASCII em maiúsculas.
     */
    public static String normalizarCnpj(String cnpj) {
        if (cnpj == null || !CARACTERES_DE_CNPJ.matcher(cnpj).matches()) {
            return null;
        }
        return cnpj.replaceAll("[ ./-]", "").toUpperCase(Locale.ROOT);
    }

    public static boolean cpfValido(String cpf) {
        String d = somenteDigitos(cpf);
        if (d == null || d.length() != 11 || todosIguais(d)) {
            return false;
        }
        return digito(d, 9, 10) == d.charAt(9) - '0' && digito(d, 10, 11) == d.charAt(10) - '0';
    }

    public static boolean cnpjValido(String cnpj) {
        String d = normalizarCnpj(cnpj);
        if (d == null || !FORMATO_DE_CNPJ.matcher(d).matches() || todosIguais(d)) {
            return false;
        }
        int[] p1 = {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        int[] p2 = {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        return digitoCnpj(d, p1) == d.charAt(12) - '0' && digitoCnpj(d, p2) == d.charAt(13) - '0';
    }

    /** Ex.: 529.982.247-25 vira ***.982.247-**. */
    public static String mascararCpf(String cpf) {
        String d = somenteDigitos(cpf);
        if (d == null || d.length() != 11) {
            return "***";
        }
        return "***." + d.substring(3, 6) + "." + d.substring(6, 9) + "-**";
    }

    private static boolean todosIguais(String d) {
        return d.chars().distinct().count() == 1;
    }

    private static int digito(String d, int tamanho, int pesoInicial) {
        int soma = 0;
        for (int i = 0; i < tamanho; i++) {
            soma += (d.charAt(i) - '0') * (pesoInicial - i);
        }
        int resto = (soma * 10) % 11;
        return resto == 10 ? 0 : resto;
    }

    /** Cada caractere vale o código ASCII menos 48 ({@code '0'}): dígitos valem 0 a 9 e {@code A} vale 17. */
    private static int digitoCnpj(String d, int[] pesos) {
        int soma = 0;
        for (int i = 0; i < pesos.length; i++) {
            soma += (d.charAt(i) - '0') * pesos[i];
        }
        int resto = soma % 11;
        return resto < 2 ? 0 : 11 - resto;
    }
}
