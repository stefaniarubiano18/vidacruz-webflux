package co.vidacruz.asistente;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class IndiceVectorialTest {
    @ParameterizedTest
    @CsvSource({
        "¿Qué es una crisis hipertensiva?,Definición",
        "¿Cuáles son las medidas iniciales ante una crisis hipertensiva?,Medidas iniciales",
        "¿Qué pasos seguir ante una crisis hipertensiva?,Medidas iniciales",
        "¿Qué evitar en una crisis hipertensiva?,Contraindicaciones",
        "¿Cómo detectar sepsis con qSOFA?,Criterios",
        "¿Cuándo se administra el primer antibiótico en sepsis?,Acciones iniciales",
        "¿En sepsis se toman hemocultivos?,Acciones iniciales",
        "¿Cómo se clasifica la deshidratación pediátrica?,Clasificación",
        "¿Cómo rehidratar a un niño con deshidratación?,Rehidratación"
    })
    void recuperaPrimeroLaSeccionEsperada(String pregunta, String seccion) {
        var r = Consulta.recuperar(pregunta);
        assertEquals(seccion,r.getFirst().fuente().seccion());
        assertTrue(r.size() <= 2);
        assertTrue(Consulta.CORPUS.containsAll(r));
    }

    @ParameterizedTest
    @ValueSource(strings={"", "¿Tratamiento de diabetes tipo 2?", "Sepsis", "Sepsis y crisis hipertensiva",
        "¿Cuánto cuesta atender una sepsis?", "¿Cómo rehidratar en deshidratación de adultos?"})
    void sinEvidenciaOAmbigua(String pregunta) {
        assertTrue(Consulta.recuperar(pregunta).isEmpty());
    }

    @Test void ordenaPorSimilitudNoPorPosicionEnCorpus() {
        var indice = new IndiceVectorial(List.of(Consulta.CORPUS.get(3),Consulta.CORPUS.get(4)));
        var r = indice.buscar("sepsis criterios lactato hemocultivos antibiótico");
        assertEquals(List.of("Acciones iniciales","Criterios"),
            r.stream().map(f -> f.fuente().seccion()).toList());
    }
}
