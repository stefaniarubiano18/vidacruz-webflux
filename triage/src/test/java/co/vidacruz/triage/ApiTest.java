package co.vidacruz.triage;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.r2dbc.core.DatabaseClient;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="TEST_DB",matches="true")
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties={"SLA=0,0,0,0,0","INTERVAL_MS=3600000","PUBLISH_MS=3600000"})
class ApiTest {
    @Autowired WebTestClient client;
    @Autowired Pacientes api;
    @Autowired DatabaseClient db;

    String datos="""
        {"nombreCompleto":"Ejemplo Test","edad":33,"frecuenciaCardiaca":130,
        "presionSistolica":180,"presionDiastolica":110,"spo2":97,"temperatura":36.8,
        "dolor":8,"gcs":15,"quejaPrincipal":"Dolor torácico"}
        """;

    WebTestClient.ResponseSpec crear(String body) {
        return client.post().uri("/triage/pacientes").header("Content-Type","application/json")
            .bodyValue(body).exchange();
    }

    WebTestClient.ResponseSpec cambiar(String id,String estado) {
        return client.patch().uri("/triage/pacientes/"+id+"/estado").bodyValue(Map.of("estado",estado)).exchange();
    }

    String nuevo() {
        return crear(datos).expectStatus().isCreated().expectBody(Map.class).returnResult()
            .getResponseBody().get("id").toString();
    }

    @Test void reporteExcluyeAltasDirectasYRespetaLimiteSuperior() {
        UUID lote = UUID.randomUUID();
        try {
            db.sql("""
                INSERT INTO pacientes(id,datos,nivel,sla_minutos,estado,fecha_registro,consulta,correlacion)
                SELECT gen_random_uuid(),'{}','URGENTE',10,'ALTA',t,
                       t + espera * interval '1 minute',:lote
                FROM (VALUES
                    (timestamptz '1998-01-01 12:00:00+00', 2),
                    (timestamptz '1998-01-01 12:01:00+00', 12),
                    (timestamptz '1998-01-01 12:02:00+00', NULL),
                    (timestamptz '1998-01-01 13:00:00+00', 99)
                ) AS casos(t,espera)
                """).bind("lote",lote.toString()).fetch().rowsUpdated().block();
            client.get().uri("/triage/reportes/operacion?desde=1998-01-01T12:00:00Z&hasta=1998-01-01T13:00:00Z")
                .header("X-API-Key",System.getenv("API_KEY")).exchange().expectStatus().isOk().expectBody()
                .jsonPath("$.length()").isEqualTo(1)
                .jsonPath("$[0].total").isEqualTo(3)
                .jsonPath("$[0].urgente").isEqualTo(3)
                .jsonPath("$[0].promedio_minutos").isEqualTo(7.0)
                .jsonPath("$[0].p95_minutos").isEqualTo(11.5);
        } finally {
            db.sql("DELETE FROM pacientes WHERE correlacion=:lote")
                .bind("lote",lote.toString()).fetch().rowsUpdated().block();
        }
    }

    @Test void auditoriaConservaSecuenciaYExcluyeDuplicados() {
        client=client.mutate().defaultHeader("X-API-Key",System.getenv("API_KEY")).build();
        String id=nuevo();
        reactor.core.publisher.Mono.when(api.escalar(),api.escalar()).block();
        cambiar(id,"EN_CONSULTA").expectStatus().isOk();
        cambiar(id,"REGISTRADO").expectStatus().isEqualTo(409);
        cambiar(id,"ALTA").expectStatus().isOk();
        var eventos=db.sql("""
            SELECT tipo,anterior,nuevo,instante,correlacion FROM auditoria
            WHERE paciente=:id ORDER BY version
            """).bind("id",UUID.fromString(id)).fetch().all().collectList().block();
        assertEquals(List.of("paciente_registrado","paciente_escalado","paciente_en_consulta","paciente_alta"),
            eventos.stream().map(e->e.get("tipo")).toList());
        assertEquals(Arrays.asList(null,"REGISTRADO","REGISTRADO","EN_CONSULTA"),
            eventos.stream().map(e->e.get("anterior")).toList());
        assertEquals(List.of("REGISTRADO","REGISTRADO","EN_CONSULTA","ALTA"),
            eventos.stream().map(e->e.get("nuevo")).toList());
        eventos.forEach(e->{ assertNotNull(e.get("instante")); assertNotNull(e.get("correlacion")); });
    }

    @Test void flujo() {
        client.get().uri("/triage/pacientes/"+UUID.randomUUID()).exchange().expectStatus().isUnauthorized();
        client=client.mutate().defaultHeader("X-API-Key",System.getenv("API_KEY")).build();
        crear(datos.replace("110","180")).expectStatus().isBadRequest();
        crear(datos.replace("130","300")).expectStatus().isBadRequest();
        String id=nuevo();
        api.escalar().then(api.escalar()).block();
        client.get().uri("/triage/pacientes/"+id).exchange().expectStatus().isOk().expectBody()
            .jsonPath("$.escalado").isEqualTo(true).jsonPath("$.nivel").isEqualTo("CRITICO");
        cambiar(id,"EN_CONSULTA").expectStatus().isOk();
        cambiar(id,"ALTA").expectStatus().isOk();
        cambiar(id,"EN_CONSULTA").expectStatus().isEqualTo(409);
        String otro=nuevo();
        cambiar(otro,"ALTA").expectStatus().isOk();
        api.escalar().block();
        assertEquals(1L,db.sql("SELECT count(*) FROM auditoria WHERE paciente IN (:a,:b) AND tipo='paciente_escalado'")
            .bind("a",UUID.fromString(id)).bind("b",UUID.fromString(otro)).map(row->row.get(0,Long.class)).one().block());
        client.get().uri("/triage/reportes/operacion?desde=2020-01-01T00:00:00Z&hasta=2100-01-01T00:00:00Z")
            .exchange().expectStatus().isOk().expectBody().jsonPath("$[0].p95_minutos").exists();
    }
}

