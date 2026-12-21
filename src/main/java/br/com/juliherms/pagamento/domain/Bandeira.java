package br.com.juliherms.pagamento.domain;

/** Bandeira do cartão, derivada do prefixo do número. Serve só para exibição; a lista é aproximada. */
public enum Bandeira {
    VISA, MASTERCARD, ELO, OUTRA;

    private static final String[] PREFIXOS_ELO = {"4011", "4312", "4389", "4514", "4576", "5041", "5066", "5090",
            "6277", "6362", "6363", "6504", "6516", "650"};

    public static Bandeira de(String numero) {
        if (numero == null || numero.isEmpty()) {
            return OUTRA;
        }
        for (String prefixo : PREFIXOS_ELO) {
            if (numero.startsWith(prefixo)) {
                return ELO;
            }
        }
        if (numero.startsWith("4")) {
            return VISA;
        }
        if (numero.length() >= 2) {
            int dois = Integer.parseInt(numero.substring(0, 2));
            if (dois >= 51 && dois <= 55) {
                return MASTERCARD;
            }
        }
        if (numero.length() >= 4) {
            int quatro = Integer.parseInt(numero.substring(0, 4));
            if (quatro >= 2221 && quatro <= 2720) {
                return MASTERCARD;
            }
        }
        return OUTRA;
    }
}
