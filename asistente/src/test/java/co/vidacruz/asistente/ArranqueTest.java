package co.vidacruz.asistente;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.reactive.server.WebTestClient;
import java.util.Map;
import java.util.UUID;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.DynamicPropertyRegistry;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties={"spring.kafka.listener.auto-startup=false","spring.kafka.bootstrap-servers=localhost:9092",
        "spring.data.redis.host=localhost","OLLAMA_URL=http://127.0.0.1:1"})
class ArranqueTest {
    static final String KEY=UUID.randomUUID().toString();
    @DynamicPropertySource static void secretos(DynamicPropertyRegistry r) {
        r.add("API_KEY",()->KEY);
        r.add("DB_PASSWORD",()->KEY);
    }
    @Autowired WebTestClient client;
    @Test void proveedorInaccesibleDevuelve503() {
        client.post().uri("/asistente/consulta").header("X-API-Key",KEY)
            .bodyValue(Map.of("pregunta","¿Cuáles son las medidas iniciales ante una crisis hipertensiva?"))
            .exchange().expectStatus().isEqualTo(503).expectBody()
            .jsonPath("$.message").isEqualTo("Asistente temporalmente no disponible. Reintente más tarde.");
    }
    @Test void sinProtocolo() {
        client.post().uri("/asistente/consulta").header("X-API-Key",KEY)
            .bodyValue(Map.of("pregunta","¿Cómo se trata la diabetes tipo 2?"))
            .exchange().expectStatus().isOk().expectBody()
            .jsonPath("$.respuesta").isEqualTo("no existe protocolo disponible")
            .jsonPath("$.fuentes").isEmpty();
    }
}
