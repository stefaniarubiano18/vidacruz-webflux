# Auditoría de VidaCruz · 24 de diciembre de 2026

**Alcance.** Contraste con el enunciado de la prueba WebFlux del 29 de octubre. Ejecución con datos sintéticos sobre Docker y la [demo HTTPS](https://vidacruz.agreeableglacier-cd8bde33.eastus2.azurecontainerapps.io). El objetivo es verificar el ejercicio técnico. No se ha validado para uso clínico.

## Evidencia por requisito

| Requisito | Evidencia observada | Resultado |
|---|---|---|
| RF-01, RN-01 y RN-02 | POST devolvió 201 para E1–E6. Niveles 1, 2, 3, 4, 5 y 1 con SLA de 5, 10, 30, 60, 120 y 5 minutos. Diez entradas inválidas y presiones iguales devolvieron 400 con el campo. El nivel 5 solo se evalúa tras descartar gravedad superior. | Verificado |
| RF-02 | GET devolvió datos, estado, flag y tiempo. Se probaron registro a consulta, consulta a alta y alta directa. Volver de ALTA a EN_CONSULTA devolvió 409. UUID inexistente devolvió 404. | Verificado |
| RF-03 y RN-03 | En Azure un caso crítico superó cinco minutos, quedó marcado y generó una alerta antes de darle el alta. En PostgreSQL dos evaluaciones concurrentes produjeron un solo evento. La sentencia exige estado REGISTRADO y flag falso. SLA e INTERVAL_MS configurables. | Verificado |
| RN-04 | ApiTest verificó paciente, timestamp, estado anterior y nuevo, correlación y secuencia de cuatro eventos. Un intento rechazado no añadió registros. No existe ruta de borrado. La marca publicado cambia sin alterar el contenido clínico del evento. | Verificado |
| RF-04 A y RN-05 | El modelo real citó PROTO-001, PROTO-002 y PROTO-003 en la sección esperada. Diabetes devolvió exclusivamente el aviso y fuentes vacías. El doble de prueba devolvió un identificador inventado y el servicio rechazó su texto. | Verificado con el índice vectorial |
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

## Almacén vectorial y anti-alucinación

La revisión 70077e6 sustituye la selección de secciones por expresiones regulares por un [índice vectorial en memoria](../asistente/src/main/java/co/vidacruz/asistente/IndiceVectorial.java). El tema delimita los protocolos candidatos. El producto escalar de los vectores TF-IDF normalizados ordena sus secciones. Los resultados con coseno inferior a 0,10 se descartan. El [ADR 02](decisiones.md) incluye la fórmula, el máximo de dos candidatos y el motivo de esta elección para siete secciones.

- Las pruebas recorren las siete secciones. La prueba de orden coloca primero el segundo fragmento de entrada por su mayor similitud. Se prueban también preguntas sin evidencia, ambiguas, vacías y fuera de dominio.
- La primera prueba del modelo real mostró que la paráfrasis «¿Qué pasos seguir ante una crisis hipertensiva?» podía quedar sin respuesta pese a una recuperación correcta. Se añadió el título del protocolo al contexto y se conservó la validación estricta del índice devuelto por Ollama.
- La pregunta «¿Cuánto cuesta atender una sepsis?» contiene el nombre de un protocolo pero carece de evidencia en él. La respuesta esperada es el aviso sin fuentes. Ambos casos están en la colección de Postman.
- El índice usa términos y sinónimos definidos localmente. No se presupone comprensión semántica general. Las respuestas literales impiden que se presente texto clínico generado libremente, pero no garantizan que toda pregunta futura recupere la sección correcta.

## Resultados reproducibles

- Maven verify con TEST_DB=true y PostgreSQL 16 temporal. Pasaron 12 casos de NivelTest, 3 de ApiTest, 4 de ConsultaTest, 2 de ArranqueTest, 16 de IndiceVectorialTest y 1 de UrgenciasTest. Total de 38 pruebas sin fallos. La prueba de proveedor inaccesible provoca un error de conexión intencional y valida la respuesta HTTP 503.
- [GitHub Actions para b8d878f](https://github.com/stefaniarubiano18/vidacruz-webflux/actions/runs/51690506329) completó correctamente Maven, la integración con PostgreSQL y el flujo de Kafka y Redis. Se ejecutó Newman 6 por separado con el modelo real.
- La imagen del asistente vector-v2 se empaquetó a partir del JAR verificado. La revisión vidacruz--0000003 recibió el 100 % del tráfico con la misma URL y capacidad configurada.

| Ejecución de Newman | Solicitudes | Aserciones | Fallos |
|---|---:|---:|---:|
| Docker, evaluación | 43 | 87 | 0 |
| Docker, SLA real | 43 | 49 | 0 |
| Azure, evaluación | 46 | 90 | 0 |
| Azure, SLA real | 43 | 49 | 0 |

Las repeticiones durante la espera de Redis y del SLA explican las diferencias en el número de solicitudes. El escalamiento dejó una sola alerta y la marca persistió tras el alta en ambos entornos.

Una prueba adicional del canal en directo detectó que el proxy cerraba conexiones tras 65 segundos sin actividad. Se añadieron comentarios SSE inmediatos y cada 20 segundos. En la revisión final una misma conexión HTTPS recibió 18 comentarios y el evento paciente_escalado a los 342 segundos desde la apertura, sin reconexión. El registro del caso ocurrió después de abrir el canal.

## Conclusión y límites

Los casos funcionales del enunciado pasaron en la demostración y se verificó el almacén vectorial en memoria. La evaluación sigue limitada a los casos probados. No se ensayaron alta disponibilidad, recuperación ante pérdida de volúmenes, carga sostenida ni validación clínica. El evaluador debe usar la URL y la clave de Azure por separado. Los JSON de Postman no contienen credenciales.
