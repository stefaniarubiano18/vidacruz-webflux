package co.vidacruz.triage;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.assertEquals;

class NivelTest {
    @ParameterizedTest(name = "{0} → {8}")
    @CsvSource({
        "E1,130,180,97,36.8,8,15,Dolor torácico,CRITICO",
        "E2,95,150,91,37,4,15,Dificultad para respirar,URGENTE",
        "E3,88,130,98,38.2,6,15,Fiebre,URGENTE_2",
        "E4,72,120,99,36.5,2,15,Herida por cortar,NO_URGENTE",
        "E5,70,115,99,36.4,0,15,Renovación de recetario,NO_URGENTE_2",
        "E6,35,80,85,35.9,0,6,Inconsciente,CRITICO",
        "Prioridad,121,120,99,36,0,15,Documentos,CRITICO",
        "FC superior,120,120,99,36,0,15,Documentos,URGENTE_2",
        "FC inferior,40,101,94,37.9,6,14,Otro,NO_URGENTE",
        "Temperatura,80,120,99,38.5,0,15,Otro,URGENTE",
        "Saturación,80,120,90,37,0,15,Otro,URGENTE",
        "Glasgow,80,120,99,37,0,8,Otro,CRITICO"
    })
    void clasifica(String caso, int fc, int sistolica, int spo2, double temperatura,
                   int dolor, int gcs, String queja, Nivel esperado) {
        assertEquals(esperado, Nivel.clasificar(fc, sistolica, spo2, temperatura, dolor, gcs, queja));
    }
}
