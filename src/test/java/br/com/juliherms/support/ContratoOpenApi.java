package br.com.juliherms.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * Regras do teste-guarda do contrato OpenAPI. Trabalha sobre o documento já lido (mapas) e devolve a lista de
 * violações, cada uma começando por {@code MÉTODO caminho}, para o erro dizer exatamente qual endpoint falhou.
 */
public final class ContratoOpenApi {

    public static final String PREFIXO = "/api/v1";
    private static final List<String> METODOS = List.of("get", "post", "put", "patch", "delete");
    private static final Set<String> ERROS_COM_CORPO = Set.of("400", "404", "409", "422", "429", "503");
    /** Únicos documentos e cartão que podem aparecer em exemplos: fictícios (CPF e CNPJ válidos, mas de teste). */
    private static final Set<String> CPFS_DE_EXEMPLO = Set.of("529.982.247-25");
    private static final Set<String> CNPJS_DE_EXEMPLO = Set.of("11.222.333/0001-81");
    private static final Set<String> CARTOES_DE_EXEMPLO = Set.of("4111111111111111");
    private static final java.util.regex.Pattern EMAIL = java.util.regex.Pattern.compile("[\\w.+-]+@[\\w.-]+");
    private static final java.util.regex.Pattern CPF = java.util.regex.Pattern.compile("\\b\\d{3}\\.\\d{3}\\.\\d{3}-\\d{2}\\b|\\b\\d{11}\\b");
    private static final java.util.regex.Pattern CNPJ = java.util.regex.Pattern.compile(
            "\\b[A-Za-z0-9]{2}\\.[A-Za-z0-9]{3}\\.[A-Za-z0-9]{3}/[A-Za-z0-9]{4}-\\d{2}\\b|\\b[A-Za-z0-9]{12}\\d{2}\\b");
    private static final java.util.regex.Pattern CARTAO = java.util.regex.Pattern.compile("\\b(?:\\d{13}|\\d{15,19})\\b");
    private static final Set<String> CAMPOS_PROIBIDOS = Set.of("senhahash", "senha", "cvv", "numerocartao", "numerocompleto");

    private ContratoOpenApi() {
    }

    /** Operações do documento no formato {@code "POST /api/v1/auth/login"}. */
    @SuppressWarnings("unchecked")
    public static Set<String> operacoesDoDocumento(Map<String, Object> doc) {
        Set<String> ops = new TreeSet<>();
        var paths = (Map<String, Object>) doc.getOrDefault("paths", Map.of());
        paths.forEach((caminho, item) -> ((Map<String, Object>) item).keySet().stream()
                .filter(METODOS::contains).forEach(m -> ops.add(m.toUpperCase() + " " + caminho)));
        return ops;
    }

    /**
     * Operações declaradas no código: métodos JAX-RS dos resources em {@code raizClasses}, com o prefixo da API.
     * Lê as classes compiladas, então um endpoint novo aparece aqui sem ninguém lembrar de registrá-lo.
     */
    public static Set<String> operacoesDoCodigo(Path raizClasses, String pacote, ClassLoader loader) {
        Set<String> ops = new TreeSet<>();
        Path pasta = raizClasses.resolve(pacote.replace('.', '/'));
        try (Stream<Path> arquivos = Files.walk(pasta)) {
            for (Path arquivo : arquivos.filter(p -> p.toString().endsWith("Resource.class")).toList()) {
                String relativo = raizClasses.relativize(arquivo).toString().replace('\\', '/').replace('/', '.');
                Class<?> tipo = Class.forName(relativo.substring(0, relativo.length() - ".class".length()), false, loader);
                var caminhoClasse = tipo.getAnnotation(jakarta.ws.rs.Path.class);
                if (caminhoClasse == null) {
                    continue;
                }
                for (var metodo : tipo.getDeclaredMethods()) {
                    String http = metodoHttp(metodo);
                    if (http == null) {
                        continue;
                    }
                    var caminhoMetodo = metodo.getAnnotation(jakarta.ws.rs.Path.class);
                    ops.add(http + " " + normalizar(caminhoClasse.value(), caminhoMetodo == null ? "" : caminhoMetodo.value()));
                }
            }
        } catch (IOException | ClassNotFoundException e) {
            throw new IllegalStateException("Não foi possível ler os resources de " + raizClasses, e);
        }
        return ops;
    }

    private static String metodoHttp(java.lang.reflect.Method metodo) {
        for (var anotacao : metodo.getAnnotations()) {
            var http = anotacao.annotationType().getAnnotation(jakarta.ws.rs.HttpMethod.class);
            if (http != null) {
                return http.value();
            }
        }
        return null;
    }

    /** Junta prefixo, caminho da classe e do método; troca {@code {id:regex}} por {@code {id}}. */
    static String normalizar(String classe, String metodo) {
        String caminho = (PREFIXO + "/" + classe + "/" + metodo).replaceAll("/+", "/").replaceAll("\\{([^}:]+):[^}]*}", "{$1}");
        return caminho.length() > 1 && caminho.endsWith("/") ? caminho.substring(0, caminho.length() - 1) : caminho;
    }

    /**
     * Aplica as regras do contrato.
     *
     * @param pendentes prefixos de caminho dos domínios ainda não documentados; ficam isentos de resumo e tag
     *                  (e só deles), e a lista diminui a cada ticket até ficar vazia
     * @param doCodigo  operações dos resources, para comparar com o documento
     */
    @SuppressWarnings("unchecked")
    public static List<String> violacoes(Map<String, Object> doc, Collection<String> pendentes, Set<String> doCodigo) {
        List<String> v = new ArrayList<>();
        var paths = (Map<String, Object>) doc.getOrDefault("paths", Map.of());
        for (var caminho : paths.entrySet()) {
            boolean pendente = pendentes.stream().anyMatch(p -> caminho.getKey().equals(p) || caminho.getKey().startsWith(p + "/"));
            for (var par : ((Map<String, Object>) caminho.getValue()).entrySet()) {
                if (!METODOS.contains(par.getKey())) {
                    continue;
                }
                String id = par.getKey().toUpperCase() + " " + caminho.getKey();
                var op = (Map<String, Object>) par.getValue();
                if (!pendente) {
                    if (!(op.get("summary") instanceof String s) || s.isBlank()) {
                        v.add(id + ": sem resumo (summary)");
                    }
                    if (!(op.get("tags") instanceof List<?> t) || t.isEmpty()) {
                        v.add(id + ": sem tag");
                    }
                }
                var respostas = (Map<String, Object>) op.getOrDefault("responses", Map.of());
                if (op.get("security") instanceof List<?> s && !s.isEmpty()) {
                    for (String codigo : List.of("401", "403")) {
                        if (!respostas.containsKey(codigo)) {
                            v.add(id + ": endpoint protegido sem resposta " + codigo);
                        }
                    }
                }
                respostas.forEach((codigo, resposta) -> verificarResposta(id, codigo, (Map<String, Object>) resposta, v));
            }
        }
        Set<String> noDoc = operacoesDoDocumento(doc);
        for (String op : new TreeSet<>(doCodigo)) {
            if (!noDoc.contains(op)) {
                v.add(op + ": existe no código e não está no documento");
            }
        }
        for (String op : noDoc) {
            if (!doCodigo.contains(op)) {
                v.add(op + ": está no documento e não existe no código");
            }
        }
        v.addAll(exemplosComDadosReais(doc));
        v.addAll(referenciasPendentes(doc));
        v.addAll(camposProibidosNasRespostas(doc));
        return v;
    }

    /**
     * Varredura simples dos exemplos do documento: e-mail só {@code @exemplo.com}; CPF, CNPJ e número de cartão só os
     * de teste conhecidos (e o cartão nunca termina em {@code 0000}, que a simulação recusa).
     */
    @SuppressWarnings("unchecked")
    static List<String> exemplosComDadosReais(Map<String, Object> doc) {
        List<String> v = new ArrayList<>();
        percorrerExemplos(doc, "", false, v);
        return v;
    }

    private static void percorrerExemplos(Object no, String caminho, boolean emExemplo, List<String> v) {
        if (no instanceof Map<?, ?> m) {
            m.forEach((k, valor) -> percorrerExemplos(valor, caminho + "/" + k,
                    emExemplo || "example".equals(k) || "examples".equals(k), v));
        } else if (no instanceof List<?> l) {
            for (int i = 0; i < l.size(); i++) {
                percorrerExemplos(l.get(i), caminho + "/" + i, emExemplo, v);
            }
        } else if (emExemplo && no instanceof String s) {
            conferirExemplo(s, caminho, v);
        }
    }

    private static void conferirExemplo(String texto, String caminho, List<String> v) {
        var email = EMAIL.matcher(texto);
        while (email.find()) {
            if (!email.group().endsWith("@exemplo.com")) {
                v.add("exemplo com e-mail que não é @exemplo.com em " + caminho + ": " + email.group());
            }
        }
        conferir(CPF, CPFS_DE_EXEMPLO, "CPF", texto, caminho, v);
        conferir(CNPJ, CNPJS_DE_EXEMPLO, "CNPJ", texto, caminho, v);
        conferir(CARTAO, CARTOES_DE_EXEMPLO, "número de cartão", texto, caminho, v);
    }

    private static void conferir(java.util.regex.Pattern padrao, Set<String> permitidos, String rotulo, String texto,
            String caminho, List<String> v) {
        var m = padrao.matcher(texto);
        while (m.find()) {
            String achado = m.group();
            if (pareceTextoComum(achado)) {
                continue;
            }
            if (permitidos.stream().noneMatch(p -> semMascara(p).equals(semMascara(achado)))) {
                v.add("exemplo com " + rotulo + " que não é o de teste em " + caminho + ": " + achado);
            }
        }
    }

    /**
     * Sem máscara e com letras, 14 caracteres que terminam em 2 dígitos também descrevem textos como
     * {@code senhaSegura123}; só é tratado como CNPJ o que passa nos dígitos verificadores.
     */
    private static boolean pareceTextoComum(String achado) {
        return achado.matches("[A-Za-z0-9]+") && !achado.matches("[0-9]+")
                && !br.com.juliherms.shared.Documentos.cnpjValido(achado);
    }

    private static String semMascara(String texto) {
        return texto.replaceAll("[./-]", "").toUpperCase(java.util.Locale.ROOT);
    }

    /** Todo {@code $ref} para um schema precisa apontar para um schema definido em {@code components}. */
    @SuppressWarnings("unchecked")
    static List<String> referenciasPendentes(Map<String, Object> doc) {
        var schemas = (Map<String, Object>) ((Map<String, Object>) doc.getOrDefault("components", Map.of()))
                .getOrDefault("schemas", Map.of());
        Set<String> usados = new TreeSet<>();
        coletar(doc.getOrDefault("paths", Map.of()), schemas, usados, new HashSet<>());
        List<String> v = new ArrayList<>();
        usados.stream().filter(n -> !schemas.containsKey(n)).forEach(n -> v.add("referência a schema inexistente: " + n));
        return v;
    }

    /** Erros com corpo são Problem Details; os códigos de erro de regra e de entrada sempre têm esse corpo. */
    @SuppressWarnings("unchecked")
    private static void verificarResposta(String id, String codigo, Map<String, Object> resposta, List<String> v) {
        boolean erro = codigo.startsWith("4") || codigo.startsWith("5");
        var conteudo = (Map<String, Object>) resposta.get("content");
        if (!erro) {
            return;
        }
        if (conteudo == null || conteudo.isEmpty()) {
            if (ERROS_COM_CORPO.contains(codigo)) {
                v.add(id + ": resposta " + codigo + " sem corpo ProblemDetails");
            }
            return;
        }
        var problema = (Map<String, Object>) conteudo.get("application/problem+json");
        String ref = problema == null ? null : (String) ((Map<String, Object>) problema.getOrDefault("schema", Map.of())).get("$ref");
        if (conteudo.size() != 1 || !"#/components/schemas/ProblemDetails".equals(ref)) {
            v.add(id + ": resposta " + codigo + " deve ser application/problem+json com ProblemDetails");
        }
    }

    /** Varre os schemas alcançáveis a partir das respostas (as entradas, como CartaoRequest, podem ter número e CVV). */
    @SuppressWarnings("unchecked")
    static List<String> camposProibidosNasRespostas(Map<String, Object> doc) {
        List<String> v = new ArrayList<>();
        var schemas = (Map<String, Object>) ((Map<String, Object>) doc.getOrDefault("components", Map.of()))
                .getOrDefault("schemas", Map.of());
        Set<String> alcancados = new TreeSet<>();
        var paths = (Map<String, Object>) doc.getOrDefault("paths", Map.of());
        paths.values().forEach(item -> ((Map<String, Object>) item).values().stream()
                .filter(Map.class::isInstance).map(o -> (Map<String, Object>) o)
                .map(op -> op.get("responses")).filter(Map.class::isInstance)
                .forEach(r -> coletar(r, schemas, alcancados, new HashSet<>())));
        for (String nome : alcancados) {
            var schema = (Map<String, Object>) schemas.get(nome);
            var props = schema == null ? Map.<String, Object>of() : (Map<String, Object>) schema.getOrDefault("properties", Map.of());
            for (String prop : props.keySet()) {
                String p = prop.toLowerCase();
                if (CAMPOS_PROIBIDOS.contains(p) || (nome.contains("Cartao") && p.equals("numero"))) {
                    v.add("schema de resposta " + nome + " expõe o campo proibido '" + prop + "'");
                }
            }
        }
        return v;
    }

    @SuppressWarnings("unchecked")
    private static void coletar(Object no, Map<String, Object> schemas, Set<String> alcancados, Set<Object> vistos) {
        if (no instanceof Map<?, ?> m) {
            if (m.get("$ref") instanceof String ref && ref.startsWith("#/components/schemas/")) {
                String nome = ref.substring("#/components/schemas/".length());
                if (alcancados.add(nome) && schemas.get(nome) != null) {
                    coletar(schemas.get(nome), schemas, alcancados, vistos);
                }
            }
            m.values().forEach(o -> coletar(o, schemas, alcancados, vistos));
        } else if (no instanceof List<?> l) {
            l.forEach(o -> coletar(o, schemas, alcancados, vistos));
        }
    }
}
