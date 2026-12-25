package co.vidacruz.asistente;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import com.fasterxml.jackson.databind.*;
import static org.junit.jupiter.api.Assertions.*;

class UrgenciasTest {
    @Test void emiteComentariosSinDatosCuandoNoHayAlertas() {
        var api=new Urgencias(null,new ObjectMapper()) {
            @Override Flux<JsonNode> alertas() { return Flux.empty(); }
        };
        var primerMensaje=api.avisos().blockFirst(Duration.ofSeconds(2));
        assertNotNull(primerMensaje);
        assertEquals("activo",primerMensaje.comment());
        assertNull(primerMensaje.data());
    }
}
