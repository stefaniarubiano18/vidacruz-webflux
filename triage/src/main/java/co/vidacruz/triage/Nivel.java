package co.vidacruz.triage;

import java.util.Locale;
import java.util.Set;

public enum Nivel {
    CRITICO, URGENTE, URGENTE_2, NO_URGENTE, NO_URGENTE_2;

    private static final Set<String> ADMINISTRATIVAS = Set.of(
        "documentos", "recolección de resultados", "renovación de recetario",
        "vacunación", "seguimiento"
    );

    public static Nivel clasificar(int fc, int sistolica, int spo2, double temperatura,
                                   int dolor, int gcs, String queja) {
        if (fc < 40 || fc > 120 || spo2 < 90 || sistolica < 90 || gcs <= 8)
            return CRITICO;
        if (spo2 <= 93 || sistolica <= 100 || temperatura >= 38.5 || gcs <= 13)
            return URGENTE;
        if (fc >= 90 || temperatura >= 38 || dolor >= 7)
            return URGENTE_2;
        return ADMINISTRATIVAS.contains(queja.strip().toLowerCase(Locale.ROOT))
            ? NO_URGENTE_2 : NO_URGENTE;
    }
}
