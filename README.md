# VidaCruz | Triaje y consulta de protocolos

Ejercicio técnico con datos sintéticos. Las reglas y textos proceden del enunciado. No utilizar para atención clínica real.

## Arranque local

Requisitos: Docker con Compose v2, contenedores Linux, PowerShell y conexión para descargar imágenes y el modelo. Desde esta carpeta ejecutar:

```powershell
./iniciar.ps1
```

El script crea un archivo .env local con dos valores aleatorios si no existe y ejecuta `docker compose up --build -d`. En otros sistemas definir API_KEY y DB_PASSWORD en el entorno antes de ejecutar ese comando. Conservar los valores mientras se reutilicen los volúmenes. Solo se publican los puertos 8080 y 8081 en localhost. Comprobar `docker compose ps -a` y `docker compose logs pull`. Esperar a que pull termine correctamente antes de consultar protocolos. Para detener sin perder datos ejecutar `docker compose down`.

## Demostración en PowerShell

```powershell
$h = @{'X-API-Key'=((Get-Content .env | Where-Object { $_ -like 'API_KEY=*' }) -split '=',2)[1]}
$t = 'http://localhost:8080/triage'
$a = 'http://localhost:8081/asistente'
$body = '{"nombreCompleto":"Caso Uno","edad":35,"frecuenciaCardiaca":130,"presionSistolica":180,"presionDiastolica":110,"spo2":97,"temperatura":36.8,"dolor":8,"gcs":15,"quejaPrincipal":"Dolor toracico"}'
$p = Invoke-RestMethod "$t/pacientes" -Headers $h -Method Post -Body $body -ContentType application/json
$p
Invoke-RestMethod "$t/pacientes/$($p.id)" -Headers $h
Invoke-RestMethod "$a/estado-urgencias" -Headers $h
Invoke-RestMethod "$a/alertas" -Headers $h
Invoke-RestMethod "$t/pacientes/$($p.id)/estado" -Method Patch -Headers $h -Body '{"estado":"EN_CONSULTA"}' -ContentType application/json
Invoke-RestMethod "$t/pacientes/$($p.id)/estado" -Method Patch -Headers $h -Body '{"estado":"ALTA"}' -ContentType application/json
Invoke-RestMethod "$t/reportes/operacion?desde=2026-01-01T00:00:00Z&hasta=2027-01-01T00:00:00Z" -Headers $h
Invoke-RestMethod "$a/consulta" -Headers $h -Method Post -Body '{"pregunta":"Cuando se administra el primer antibiotico en sepsis?"}' -ContentType application/json
```

El registro devuelve 201, CRITICO, REGISTRADO y 5 minutos por defecto. Repetir el alta devuelve 409. Los conteos pueden tardar unos segundos. Para probar la alerta, añadir líneas SLA=0,10,30,60,120 e INTERVAL_MS=1000 en .env, repetir el arranque y registrar otro paciente sin pasarlo a consulta. El SLA queda fijado al registrarse. Usar solo datos ficticios.

## Arquitectura

```mermaid
flowchart LR
  Cliente --> T[Triaje WebFlux]
  T -->|R2DBC| P[(PostgreSQL)]
  P -->|Auditoría pendiente| T
  T -->|JSON| K[Kafka]
  K --> A[Asistente WebFlux]
  Cliente --> A
  A --> R[(Redis)]
  A --> S[Spring AI e índice TF-IDF]
  S --> O[Ollama]
  A -->|SSE| Equipo
```

Java 21, Spring Boot 3, Maven, Reactor. Dos aplicaciones independientes y un módulo común de autenticación. Los controladores coordinan operaciones reactivas, la clasificación es una función pura y PostgreSQL aplica las condiciones concurrentes. El asistente recupera las secciones mediante vectores TF-IDF en memoria y similitud del coseno. Ver [decisiones](docs/decisiones.md).

- RN-01 evalúa la mayor gravedad primero. Solo se especializa el nivel 4 en nivel 5 si la queja corresponde a la lista administrativa, ignorando mayúsculas y espacios externos.
- RF-05 agrupa por hora UTC del registro en el intervalo [desde,hasta). Las altas directas y esperas abiertas cuentan como registros y se excluyen del promedio y p95. Se omiten horas vacías.
- Cada API exige X-API-Key excepto las sondas /actuator/health/liveness y /actuator/health/readiness. En Azure exigir HTTPS. Evitar enviar secretos al repositorio o en parámetros de URL.
- Logs JSON ECS y X-Correlation-ID por solicitud. Métricas Micrometer triage.clasificaciones por nivel, triage.escalamientos y llm.latencia. Para consultar /actuator/metrics, habilitar MANAGEMENT_ENDPOINTS_WEB_EXPOSURE_INCLUDE=health,metrics en red privada.

## Pruebas

Consulta la [guía de Postman](postman/README.md) y la [auditoría por requisito](docs/auditoria.md). Las dos colecciones se importan con un entorno Local o Azure. La clave se configura solo en el valor local de apiKey.

Java 21 y Maven 3.9. Ejecutar `mvn verify`. Para incluir ApiTest, definir TEST_DB=true, DB_URL=r2dbc:postgresql://localhost:5432/vida, DB_PASSWORD y API_KEY. Usar exclusivamente una base desechable con usuario vida y permiso de crear tablas. Este test configura SLA cero y modifica registros. La CI crea PostgreSQL temporal y ejecuta también scripts/flujo.py sobre Compose vacío. La IA se simula en pruebas automatizadas. Para evaluar el modelo real repetir las tres preguntas del enunciado y verificar PROTO-001, PROTO-002 y el aviso sin fuentes, respectivamente.

## Entrega

[Demo en Azure Container Apps](https://vidacruz.agreeableglacier-cd8bde33.eastus2.azurecontainerapps.io) · [Infraestructura e instrucciones](docs/azure.md). Para las pruebas remotas, utilizar la clave de Azure entregada por canal privado. El entorno de demostración usa almacenamiento efímero y solo admite datos ficticios.
