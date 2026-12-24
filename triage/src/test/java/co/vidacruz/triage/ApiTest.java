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

