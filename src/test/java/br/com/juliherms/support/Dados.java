package br.com.juliherms.support;

import br.com.juliherms.shared.Documentos;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** Gera dados de teste válidos e únicos. */
public final class Dados {

    public static final String SENHA = "senhaSegura123";

    private Dados() {
    }

    public static String email() {
        return "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 16) + "@teste.com";
    }

    public static String cpf() {
        var r = ThreadLocalRandom.current();
        while (true) {
            String base = String.format("%09d", r.nextInt(1_000_000_000));
            for (int dv = 0; dv < 100; dv++) {
                String c = base + String.format("%02d", dv);
                if (Documentos.cpfValido(c)) {
                    return c;
                }
            }
        }
    }

    public static String cnpj() {
        var r = ThreadLocalRandom.current();
        while (true) {
            String base = String.format("%012d", r.nextLong(1_000_000_000_000L));
            for (int dv = 0; dv < 100; dv++) {
                String c = base + String.format("%02d", dv);
                if (Documentos.cnpjValido(c)) {
                    return c;
                }
            }
        }
    }

    /** CNPJ com letras na raiz, sem máscara, em maiúsculas. */
    public static String cnpjAlfanumerico() {
        var r = ThreadLocalRandom.current();
        while (true) {
            var base = new StringBuilder("AB");
            for (int i = 0; i < 10; i++) {
                base.append("0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ".charAt(r.nextInt(36)));
            }
            for (int dv = 0; dv < 100; dv++) {
                String c = base + String.format("%02d", dv);
                if (Documentos.cnpjValido(c)) {
                    return c;
                }
            }
        }
    }

    public static Map<String, Object> endereco() {
        var e = new HashMap<String, Object>();
        e.put("logradouro", "Rua das Flores");
        e.put("numero", "100");
        e.put("complemento", "Apto 12");
        e.put("bairro", "Centro");
        e.put("cidade", "São Paulo");
        e.put("uf", "SP");
        e.put("cep", "01001-000");
        return e;
    }

    public static Map<String, Object> cliente(String email, String cpf) {
        var m = new HashMap<String, Object>();
        m.put("nome", "Ana Cliente");
        m.put("email", email);
        m.put("senha", SENHA);
        m.put("cpf", cpf);
        m.put("telefone", "11999990000");
        m.put("endereco", endereco());
        return m;
    }

    public static Map<String, Object> entregador(String email, String cpf) {
        var m = new HashMap<String, Object>();
        m.put("nome", "Bruno Entregador");
        m.put("email", email);
        m.put("senha", SENHA);
        m.put("cpf", cpf);
        m.put("veiculo", "Moto");
        return m;
    }

    public static Map<String, Object> restaurante(String email, String cnpj) {
        var m = new HashMap<String, Object>();
        m.put("nomeResponsavel", "Carla Dona");
        m.put("email", email);
        m.put("senha", SENHA);
        m.put("nomeRestaurante", "Pizzaria Boa");
        m.put("cnpj", cnpj);
        m.put("endereco", endereco());
        m.put("taxaEntrega", "7.50");
        return m;
    }

    public static Map<String, Object> restaurante(String email, String cnpj, String nomeRestaurante, String cidade) {
        var m = restaurante(email, cnpj);
        m.put("nomeRestaurante", nomeRestaurante);
        var e = endereco();
        e.put("cidade", cidade);
        m.put("endereco", e);
        return m;
    }

    /** Prefixo único para isolar os dados de um teste num banco compartilhado. */
    public static String marca() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    public static Map<String, Object> login(String email, String senha) {
        return Map.of("email", email, "senha", senha);
    }
}
