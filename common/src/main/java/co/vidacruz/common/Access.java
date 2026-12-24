package co.vidacruz.common;

import java.util.UUID;
import java.security.MessageDigest;
import static java.nio.charset.StandardCharsets.UTF_8;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.server.*;
import reactor.core.publisher.Mono;
import org.slf4j.LoggerFactory;

@Component
public class Access implements WebFilter {
    private final byte[] key;

    public Access(@Value("${API_KEY}") String key) {
        if (key.isBlank()) throw new IllegalArgumentException("API_KEY vacía");
        this.key = key.getBytes(UTF_8);
    }

    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        var request = exchange.getRequest();
        var response = exchange.getResponse();
        String path = request.getPath().value();
        String id = UUID.randomUUID().toString();
        response.getHeaders().set("X-Correlation-ID", id);
        String supplied = request.getHeaders().getFirst("X-API-Key");
        if (!path.matches("/actuator/health(/readiness|/liveness)?") &&
            (supplied == null || !MessageDigest.isEqual(key,supplied.getBytes(UTF_8)))) {
            response.setRawStatusCode(401);
            return response.setComplete();
        }
        return chain.filter(exchange).doFinally(signal -> LoggerFactory.getLogger(Access.class)
            .atInfo().addKeyValue("correlationId", id).log("{}", request.getMethod()));
    }
}
