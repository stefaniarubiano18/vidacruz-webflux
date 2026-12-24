package co.vidacruz.triage;

import java.util.*;
import java.time.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.http.HttpStatus;
import com.fasterxml.jackson.databind.*;
import io.micrometer.core.instrument.MeterRegistry;
import reactor.core.publisher.*;
import reactor.core.scheduler.Schedulers;

@RestController
@RequestMapping("/triage")
public class Pacientes {
    record Registro(@NotBlank @Size(min=3,max=100) String nombreCompleto,
        @NotNull @Min(0) @Max(120) Integer edad,
        @NotNull @Min(20) @Max(250) Integer frecuenciaCardiaca,
        @NotNull @Min(60) @Max(260) Integer presionSistolica,
        @NotNull @Min(30) @Max(160) Integer presionDiastolica,
        @NotNull @Min(70) @Max(100) Integer spo2,
        @NotNull @Min(34) @Max(42) Double temperatura,
        @NotNull @Min(0) @Max(10) Integer dolor,
        @NotNull @Min(3) @Max(15) Integer gcs,
        @NotBlank String quejaPrincipal) {}
    record Cambio(@NotBlank String estado) {}

    final DatabaseClient db;
    final KafkaTemplate<String,String> kafka;
    final ObjectMapper json;
    final MeterRegistry metrics;
    final int[] sla;

    Pacientes(DatabaseClient db, KafkaTemplate<String,String> kafka, ObjectMapper json,
              MeterRegistry metrics, @Value("${SLA:5,10,30,60,120}") int[] sla) {
        this.db=db;
        this.kafka=kafka;
        this.json=json;
        this.metrics=metrics;
        this.sla=sla;
        if (sla.length!=5 || Arrays.stream(sla).anyMatch(x->x<0))
            throw new IllegalArgumentException("SLA requiere cinco minutos configurados por nivel");
    }

    @ExceptionHandler(WebExchangeBindException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    List<String> errores(WebExchangeBindException e) {
        return e.getFieldErrors().stream().map(x->x.getField()+" "+x.getDefaultMessage()).toList();
    }

    // El mismo comando SQL escribe el cambio y la auditoría pendiente de envío.
    static final String AUDIT = """
        , evento AS (
          INSERT INTO auditoria(paciente,anterior,nuevo,tipo,nivel,version,correlacion)
          SELECT id, anterior, estado, tipo, nivel, version, correlacion FROM cambio
          RETURNING paciente
        ) SELECT id,nivel,sla_minutos AS "slaMinutos",estado,fecha_registro AS "fechaRegistro",
          escalado FROM cambio
        """;

    static String trace(ServerHttpResponse response) {
        return response.getHeaders().getFirst("X-Correlation-ID");
    }

    @PostMapping("/pacientes")
    @ResponseStatus(HttpStatus.CREATED)
    Mono<Map<String,Object>> crear(@Valid @RequestBody Registro r, ServerHttpResponse response) {
        if (r.presionDiastolica>=r.presionSistolica)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"presionDiastolica debe ser menor que presionSistolica");
        Nivel nivel=Nivel.clasificar(r.frecuenciaCardiaca,r.presionSistolica,r.spo2,
            r.temperatura,r.dolor,r.gcs,r.quejaPrincipal);
        return db.sql("""
            WITH cambio AS (
              INSERT INTO pacientes(id,datos,nivel,sla_minutos,correlacion)
              VALUES (:id,cast(:datos as jsonb),:nivel,:sla,:trace)
              RETURNING *,cast(null as text) anterior,'paciente_registrado' tipo
            )
            """+AUDIT).bind("id",UUID.randomUUID()).bind("datos",json.valueToTree(r).toString())
            .bind("nivel",nivel.name()).bind("sla",sla[nivel.ordinal()]).bind("trace",trace(response))
            .fetch().one().doOnNext(x->metrics.counter("triage.clasificaciones","nivel",nivel.name()).increment());
    }

    @PatchMapping("/pacientes/{id}/estado")
    Mono<Map<String,Object>> cambiar(@PathVariable UUID id,@Valid @RequestBody Cambio c,ServerHttpResponse response) {
        return db.sql("""
            WITH actual AS (SELECT id,estado FROM pacientes WHERE id=:id FOR UPDATE),
            cambio AS (
              UPDATE pacientes p SET estado=:estado,desde=now(),version=version+1,correlacion=:trace,
                consulta=CASE WHEN :estado='EN_CONSULTA' THEN now() ELSE consulta END
              FROM actual a WHERE p.id=a.id AND
                ((a.estado='REGISTRADO' AND :estado IN ('EN_CONSULTA','ALTA')) OR
                 (a.estado='EN_CONSULTA' AND :estado='ALTA'))
              RETURNING p.*,a.estado anterior,'paciente_'||lower(p.estado) tipo
            )
            """+AUDIT).bind("id",id).bind("estado",c.estado).bind("trace",trace(response))
            .fetch().one().switchIfEmpty(buscar(id).flatMap(p->Mono.error(new ResponseStatusException(
                HttpStatus.CONFLICT,"Transición inválida desde "+p.get("estado")+" a "+c.estado))));
    }

    @GetMapping("/pacientes/{id}")
    Mono<Map<String,Object>> buscar(@PathVariable UUID id) {
        return db.sql("""
            SELECT id,cast(datos as text) datos,nivel,estado,escalado,sla_minutos AS "slaMinutos",
              fecha_registro AS "fechaRegistro",extract(epoch from now()-desde) AS "segundosEnEstado"
            FROM pacientes WHERE id=:id
            """).bind("id",id).fetch().one().map(row->{
                Map<String,Object> result=new LinkedHashMap<>(row);
                try { result.put("datos",json.readTree(row.get("datos").toString())); }
                catch(Exception e) { throw new IllegalStateException(e); }
                return result;
            }).switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND,"Paciente inexistente")));
    }

    @Scheduled(fixedDelayString="${INTERVAL_MS:10000}")
    public Mono<Void> escalar() {
        return Mono.defer(()->db.sql("""
            WITH cambio AS (
              UPDATE pacientes SET escalado=true,version=version+1,correlacion=cast(gen_random_uuid() as text)
              WHERE estado='REGISTRADO' AND NOT escalado
              AND now()>fecha_registro+sla_minutos*interval '1 minute'
              RETURNING *,estado anterior,'paciente_escalado' tipo
            )
            """+AUDIT).fetch().all().doOnNext(x->metrics.counter("triage.escalamientos").increment()).then());
    }

    @Scheduled(fixedDelayString="${PUBLISH_MS:1000}")
    public Mono<Void> publicar() {
        return Mono.defer(()->db.sql("""
            SELECT secuencia,paciente,cast(json_build_object('id',paciente,'tipo',tipo,'nivel',nivel,
              'estado',nuevo,'version',version,'correlacion',correlacion,'instante',instante) as text) mensaje
            FROM auditoria WHERE NOT publicado ORDER BY secuencia LIMIT 100
            """).fetch().all().collectList().flatMapMany(Flux::fromIterable)
            .concatMap(row->Mono.fromFuture(()->kafka.send("triaje.eventos",row.get("paciente").toString(),
                row.get("mensaje").toString())).subscribeOn(Schedulers.boundedElastic())
                .flatMap(ack->db.sql("UPDATE auditoria SET publicado=true WHERE secuencia=:s")
                    .bind("s",row.get("secuencia")).fetch().rowsUpdated())).then());
    }

    @GetMapping("/reportes/operacion")
    Flux<Map<String,Object>> reporte(@RequestParam Instant desde,@RequestParam Instant hasta) {
        if (!desde.isBefore(hasta)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"desde debe preceder a hasta");
        return db.sql("""
            WITH base AS (
              SELECT date_trunc('hour',fecha_registro,'UTC') hora,nivel,
                extract(epoch from consulta-fecha_registro)/60 espera
              FROM pacientes WHERE fecha_registro>=:inicio AND fecha_registro<:fin
            )
            SELECT hora,count(*) total,count(*) FILTER(WHERE nivel='CRITICO') critico,
              count(*) FILTER(WHERE nivel='URGENTE') urgente,count(*) FILTER(WHERE nivel='URGENTE_2') urgente_2,
              count(*) FILTER(WHERE nivel='NO_URGENTE') no_urgente,
              count(*) FILTER(WHERE nivel='NO_URGENTE_2') no_urgente_2,
              avg(espera) promedio_minutos,percentile_cont(0.95) WITHIN GROUP(ORDER BY espera) p95_minutos
            FROM base GROUP BY hora ORDER BY hora
            """).bind("inicio",desde).bind("fin",hasta).fetch().all();
    }
}
