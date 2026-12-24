package co.vidacruz.asistente;

import java.text.Normalizer;
import java.util.*;
import java.util.stream.Collectors;
import static co.vidacruz.asistente.Consulta.Fragmento;

/** Índice TF-IDF inmutable. Cada dimensión es un término normalizado del corpus. */
final class IndiceVectorial {
    private record Entrada(Fragmento fragmento, Map<String,Double> vector) {}
    private record Resultado(Fragmento fragmento, double similitud) {}
    private final Map<String,Double> idf;
    private final List<Entrada> entradas;
    private static final double UMBRAL = 0.10;
    private static final Set<String> VACIAS = Set.of("que","del","las","los","para","con",
        "una","por","sin","hay","mas","ante","como","cual","cuando","cuales","tras","primera");

    IndiceVectorial(List<Fragmento> corpus) {
        List<List<String>> documentos = corpus.stream().map(f ->
            terminos(f.fuente().seccion()+" "+f.temas()+" "+f.texto())).toList();
        Map<String,Integer> frecuencia = new HashMap<>();
        for (var doc : documentos)
            new HashSet<>(doc).forEach(t -> frecuencia.merge(t,1,Integer::sum));
        idf = frecuencia.entrySet().stream().collect(Collectors.toUnmodifiableMap(
            Map.Entry::getKey, e -> 1 + Math.log((1.0 + corpus.size()) / (1 + e.getValue()))));
        var filas = new ArrayList<Entrada>();
        for (int i=0; i<corpus.size(); i++)
            filas.add(new Entrada(corpus.get(i), vector(documentos.get(i))));
        entradas = List.copyOf(filas);
    }

    private static String normalizar(String texto) {
        return Normalizer.normalize(texto.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
            .replaceAll("\\p{M}", "").replaceAll("[^a-z0-9]+"," ").strip();
    }

    private static List<String> terminos(String texto) {
        return Arrays.stream(normalizar(texto).replace("que es","definicion").split(" "))
            .filter(t -> t.length() >= 3 && !VACIAS.contains(t))
            .map(t -> switch (t) {
                case "antibioticos", "antibioterapia" -> "antibiotico";
                case "clasificar", "clasifico", "clasifican" -> "clasificacion";
                case "reponer", "rehidrato" -> "rehidratacion";
                case "contraindicado", "contraindicados" -> "contraindicaciones";
                case "pasos" -> "medidas";
                case "detectar", "reconocer" -> "identifica";
                default -> t;
            }).toList();
    }

    private Map<String,Double> vector(List<String> palabras) {
        Map<String,Double> pesos = new HashMap<>();
        for (String t : palabras) if (idf.containsKey(t)) pesos.merge(t,1.0,Double::sum);
        pesos.replaceAll((t,n) -> (1 + Math.log(n)) * idf.get(t));
        double norma = Math.sqrt(pesos.values().stream().mapToDouble(x -> x*x).sum());
        if (norma == 0) return Map.of();
        pesos.replaceAll((t,p) -> p / norma);
        return Map.copyOf(pesos);
    }

    // Restringir el dominio antes de comparar evita citar un protocolo por una
    // coincidencia genérica como "tratamiento" en una patología no cubierta.
    private static String protocolo(String q) {
        var temas = new ArrayList<String>();
        if (q.matches(".*\\bcrisis hipertensiva\\b.*")) temas.add("PROTO-001");
        if (q.matches(".*\\b(sepsis|qsofa)\\b.*")) temas.add("PROTO-002");
        if (q.contains("deshidratacion") && q.matches(".*(pediatr|nino|nina|infantil).*"))
            temas.add("PROTO-003");
        return temas.size()==1 ? temas.getFirst() : "";
    }

    List<Fragmento> buscar(String pregunta) {
        String q = normalizar(pregunta);
        String tema = protocolo(q);
        if (tema.isEmpty()) return List.of();
        var consulta = vector(terminos(q.replace("qsofa","criterios")));
        if (consulta.isEmpty()) return List.of();
        // El producto escalar de dos vectores unitarios es su coseno.
        return entradas.stream().filter(e -> e.fragmento.fuente().protocolo().equals(tema))
            .map(e -> new Resultado(e.fragmento, consulta.entrySet().stream()
                .mapToDouble(t -> t.getValue()*e.vector.getOrDefault(t.getKey(),0.0)).sum()))
            .filter(r -> r.similitud >= UMBRAL)
            .sorted(Comparator.comparingDouble(Resultado::similitud).reversed())
            .limit(2).map(Resultado::fragmento).toList();
    }
}
