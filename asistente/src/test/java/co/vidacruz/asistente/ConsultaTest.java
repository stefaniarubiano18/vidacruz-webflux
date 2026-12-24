package co.vidacruz.asistente;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.*;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.web.server.ResponseStatusException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import reactor.core.publisher.Flux;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ConsultaTest {
    ChatModel model=mock(ChatModel.class);
    Consulta servicio=new Consulta(model,new SimpleMeterRegistry());
    String crisis="¿Cuáles son las medidas iniciales ante una crisis hipertensiva?";

    Consulta.Respuesta preguntar(String q) {
        return servicio.consultar(new Consulta.Pregunta(q)).block();
    }

    @Test void citas() {
        when(model.stream(any(Prompt.class))).thenReturn(Flux.just(new ChatResponse(List.of(new Generation(new org.springframework.ai.chat.messages.AssistantMessage("1"))))));
        assertEquals("PROTO-001",preguntar(crisis).fuentes().getFirst().protocolo());
        var r=preguntar("¿Cuándo se administra el primer antibiótico en sepsis?");
        assertEquals("PROTO-002",r.fuentes().getFirst().protocolo());
        assertTrue(r.respuesta().contains("primera hora"));
    }

    @Test void fueraDelCorpus() {
        assertEquals(Consulta.NADA,preguntar("¿Cuál es el tratamiento de primera línea para la diabetes tipo 2?"));
        verifyNoInteractions(model);
    }

    @Test void descartaTextoInventado() {
        when(model.stream(any(Prompt.class))).thenReturn(Flux.just(new ChatResponse(List.of(new Generation(new org.springframework.ai.chat.messages.AssistantMessage("PROTO-999"))))));
        assertEquals(Consulta.NADA,preguntar(crisis));
    }

    @Test void circuitoAbierto() {
        when(model.stream(any(Prompt.class))).thenReturn(Flux.error(new IllegalStateException()));
        for(int i=0;i<4;i++)
            assertEquals(503,assertThrows(ResponseStatusException.class,()->preguntar(crisis)).getStatusCode().value());
        verify(model,times(3)).stream(any(Prompt.class));
    }
}


