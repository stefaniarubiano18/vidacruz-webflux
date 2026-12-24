# Auditoría de VidaCruz · 24 de diciembre de 2026

**Alcance.** Contraste con el enunciado de la prueba WebFlux del 29 de octubre. Ejecución con datos sintéticos sobre Docker y la [demo HTTPS](https://vidacruz.agreeableglacier-cd8bde33.eastus2.azurecontainerapps.io). El objetivo es verificar el ejercicio técnico. No se ha validado para uso clínico.

## Evidencia por requisito

| Requisito | Evidencia observada | Resultado |
|---|---|---|
| RF-01, RN-01 y RN-02 | POST devolvió 201 para E1–E6. Niveles 1, 2, 3, 4, 5 y 1 con SLA de 5, 10, 30, 60, 120 y 5 minutos. Diez entradas inválidas y presiones iguales devolvieron 400 con el campo. El nivel 5 solo se evalúa tras descartar gravedad superior. | Verificado |
| RF-02 | GET devolvió datos, estado, flag y tiempo. Se probaron registro a consulta, consulta a alta y alta directa. Volver de ALTA a EN_CONSULTA devolvió 409. UUID inexistente devolvió 404. | Verificado |
| RF-03 y RN-03 | En Azure un caso crítico superó cinco minutos, quedó marcado y generó una alerta antes de darle el alta. En PostgreSQL dos evaluaciones concurrentes produjeron un solo evento. La sentencia exige estado REGISTRADO y flag falso. SLA e INTERVAL_MS configurables. | Verificado |
| RN-04 | ApiTest verificó paciente, timestamp, estado anterior y nuevo, correlación y secuencia de cuatro eventos. Un intento rechazado no añadió registros. No existe ruta de borrado. La marca publicado cambia sin alterar el contenido clínico del evento. | Verificado |
| RF-04 A y RN-05 | El modelo real citó PROTO-001, PROTO-002 y PROTO-003 en la sección esperada. Diabetes devolvió exclusivamente el aviso y fuentes vacías. El doble de prueba devolvió un identificador inventado y el servicio rechazó su texto. | Casos aprobados. Revisar recuperación vectorial |
| RF-04 B | El conteo aumentó en dos críticos y uno de cada otro nivel. EN_CONSULTA se mantuvo activo. Tras seis altas se recuperó el conteo original. La proyección utiliza Kafka y Redis con versión por paciente, sin consultar al servicio de triaje. | Verificado |
| RF-05 | Consulta por hora UTC con FILTER, AVG y percentile_cont en PostgreSQL. Con esperas de 2 y 12 minutos, un alta directa y un registro en el límite superior se obtuvieron 3 registros, media 7 y p95 11,5. | Verificado |
| RF-06 | Se observó un mensaje paciente_escalado en el stream SSE local con tipo text/event-stream y una alerta en la bandeja de Azure. El ADR 03 justifica el canal y sus límites. | Verificado |

## Revisión técnica y entregables

- **Stack reactivo.** Dos aplicaciones Spring Boot 3, WebFlux y R2DBC. No se observó block() en código de producción. La publicación Kafka usa boundedElastic. La inspección de código no equivale a una prueba de carga ni a instrumentación de bloqueo.
- **Mensajería.** El publicador procesa lotes de hasta cien filas por orden de secuencia. PostgreSQL local confirmó envíos de los cuatro tipos al topic triaje.eventos. Es posible la reentrega tras una caída. La vista usa versión y la bandeja deduplica por paciente. No se ensayó la pérdida completa de Redis.
- **Resiliencia.** Resilience4j abrió el circuito después de tres fallos simulados. La integración HTTP contra un proveedor inaccesible confirmó 503 y mensaje explícito. La prueba no interrumpe al proveedor real de Azure.
- **Observabilidad.** Las cuatro sondas locales de liveness y readiness devolvieron UP y los identificadores X-Correlation-ID aparecieron en los logs. Se revisó la instrumentación Micrometer de clasificación por nivel, escalamiento y latencia del LLM. No se verificó exportación externa. OpenTelemetry es opcional y no está implementado.
- **Seguridad.** Las solicitudes sin clave recibieron 401. Los entornos Postman incluyen apiKey vacío. Ollama local no requiere clave de un tercero. La clave compartida no diferencia perfiles médicos. Usar únicamente datos ficticios.
- **Infraestructura.** Docker Compose se inicia con un comando. Azure Container Apps tiene proxy HTTPS, identidad de lectura del registro, una réplica y sondas. Se incluyen los [archivos utilizados](../azure/) y los [manifiestos de Kubernetes](../k8s/) alternativos. No se ejecutó AKS. El almacenamiento en la demo es efímero, por lo que al reemplazar contenedores se pueden perder auditoría y eventos.
- **Entrega.** [Repositorio público](https://github.com/stefaniarubiano18/vidacruz-webflux), README con diagrama y ejecución, [tres ADR](decisiones.md), [decisión de Azure](azure.md), pruebas automatizadas, [colecciones y guía](../postman/README.md). El evaluador necesita recibir la clave por separado. No publicar secretos en el repositorio ni en archivos de Postman compartidos.

## Resultados reproducibles

- Maven verify con TEST_DB=true y PostgreSQL 16 aislado en Docker. Pasaron 12 casos de NivelTest, 3 de ApiTest, 4 de ConsultaTest y 2 de ArranqueTest. El error de conexión del test de caída del modelo es intencional.
- Newman 6, colección principal. Local completó 43 solicitudes y 85 aserciones. Azure completó 41 solicitudes y 83 aserciones. Cero fallos. Las esperas de Redis explican las repeticiones.
- Newman 6, colección SLA real en Docker. Pasaron 49 aserciones en 43 solicitudes. Se verificaron la alerta única y la persistencia del flag tras el alta. El SLA de Azure se verificó por separado con un cliente HTTP.
- [Validación en GitHub Actions](https://github.com/stefaniarubiano18/vidacruz-webflux/actions/runs/51676872161). La ejecución de 297ef46 terminó correctamente. El flujo ejecuta Maven con PostgreSQL y una prueba de integración entre servicios. Las colecciones de Postman se ejecutaron aparte.

## Punto abierto antes de la entrega

El enunciado deja a elección el almacén vectorial y menciona memoria, pgvector o Redis. La implementación evaluada usa Spring AI con recuperación léxica por tema y expresiones regulares. No almacena vectores. El modelo selecciona el índice de una sección y la respuesta reproduce su texto literal. Las citas son verificables, pero puede omitir paráfrasis o seleccionar una sección irrelevante. El cumplimiento estricto del componente vectorial queda pendiente. Los casos aprobados no prueban el comportamiento de todas las preguntas posibles.

