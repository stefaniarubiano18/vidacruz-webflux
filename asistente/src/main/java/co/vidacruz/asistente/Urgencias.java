package co.vidacruz.asistente;

import java.util.*;
import java.time.Duration;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.web.bind.annotation.*;
import com.fasterxml.jackson.databind.*;
import reactor.core.publisher.*;

@RestController
@RequestMapping("/asistente")
class Urgencias {
    final ReactiveStringRedisTemplate redis;
    final ObjectMapper mapper;

    Urgencias(ReactiveStringRedisTemplate redis,ObjectMapper mapper) {
        this.redis=redis;
        this.mapper=mapper;
    }

    // Una ejecución atómica por mensaje. Se conserva la versión incluso tras el alta.
    static final RedisScript<Long> UPDATE=RedisScript.of("""
        if ARGV[4]=='paciente_escalado' and redis.call('HSETNX',KEYS[4],ARGV[1],1)==1 then
          redis.call('LPUSH',KEYS[3],ARGV[5])
          redis.call('LTRIM',KEYS[3],0,99)
        end
        local old=redis.call('HGET',KEYS[1],ARGV[1])
        if old and tonumber(old)>=tonumber(ARGV[2]) then return 0 end
        if old then redis.call('HINCRBY',KEYS[2],ARGV[3],-1) end
        if ARGV[6]~='ALTA' then redis.call('HINCRBY',KEYS[2],ARGV[3],1) end
        redis.call('HSET',KEYS[1],ARGV[1],ARGV[2])
        return 1
        """,Long.class);

    @KafkaListener(topics="triaje.eventos",groupId="vista-v1")
    public Mono<Void> consumir(String raw) throws Exception {
        JsonNode e=mapper.readTree(raw);
        return redis.execute(UPDATE,List.of("versiones","niveles","alertas","avisados"),
            List.of(e.required("id").asText(),e.required("version").asText(),e.required("nivel").asText(),
                e.required("tipo").asText(),raw,e.required("estado").asText())).then();
    }

    @GetMapping("/estado-urgencias")
    Mono<Map<String,Long>> estado() {
        return redis.<String,String>opsForHash().entries("niveles")
            .collect(()->new TreeMap<>(Map.of("CRITICO",0L,"URGENTE",0L,"URGENTE_2",0L,
                "NO_URGENTE",0L,"NO_URGENTE_2",0L)),(m,e)->m.put(e.getKey(),Long.valueOf(e.getValue())));
    }

    @GetMapping(value="/alertas/stream",produces="text/event-stream")
    Flux<ServerSentEvent<JsonNode>> avisos() {
        var eventos = Flux.defer(this::alertas).repeatWhen(done->done.delayElements(Duration.ofSeconds(5)))
            .distinct(e->e.get("id").asText(),()->new java.util.LinkedHashSet<String>())
            .map(e -> ServerSentEvent.builder(e).id(e.get("id").asText()).build());
        // Un comentario SSE mantiene el proxy activo sin emitir un mensaje clínico.
        var latidos = Flux.interval(Duration.ZERO,Duration.ofSeconds(20))
            .onBackpressureDrop()
            .map(i -> ServerSentEvent.<JsonNode>builder().comment("activo").build());
        return Flux.merge(latidos,eventos).take(Duration.ofMinutes(15));
    }

    @GetMapping("/alertas")
    Flux<JsonNode> alertas() {
        return redis.opsForList().range("alertas",0,99).map(s->{
            try { return mapper.readTree(s); } catch(Exception ex) { throw new IllegalStateException(ex); }
        });
    }
}

