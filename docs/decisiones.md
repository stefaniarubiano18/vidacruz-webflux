# Decisiones de arquitectura

## ADR 01 · Transacción local y publicación diferida

El registro debe funcionar aunque el asistente o Kafka estén caídos. Cada cambio y su fila de auditoría se escriben con una misma sentencia SQL. El publicador lee hasta 100 pendientes por ciclo, envía en orden y marca la confirmación. Se aísla la operación potencialmente bloqueante de KafkaTemplate en boundedElastic. La actualización condicional de escalamiento exige REGISTRADO y escalado falso. El bloqueo de fila serializa las transiciones.

Topic triaje.eventos, clave UUID del paciente. Ejemplo de valor JSON:

```json
{"id":"48179d54-4beb-4129-a902-7ff84439630a","tipo":"paciente_registrado","nivel":"CRITICO","estado":"REGISTRADO","version":1,"instante":"2026-12-24T10:00:00Z","correlacion":"d3bfaad2-6611-4032-a013-1b31519d5358"}
```

Otros tipos: paciente_en_consulta, paciente_alta, paciente_escalado. No se exponen nombre ni signos. Un fallo tras el envío puede provocar reentrega. Redis aplica una operación Lua atómica e ignora versiones repetidas o antiguas para el conteo. ALTA es terminal y el nivel es inmutable. Para reconstruir una vista perdida se requiere un grupo nuevo desde earliest, Redis vacío y conservar todo el historial en Kafka. La retención predeterminada limita esa recuperación. Un entorno productivo requeriría políticas de retención, reintento y recuperación verificadas.

## ADR 02 · Almacén vectorial en memoria y generación restringida

El corpus del ejercicio tiene siete secciones. Al cargar Consulta, IndiceVectorial construye un almacén inmutable en la JVM. Cada fila conserva la referencia a su fuente y un vector disperso TF-IDF calculado sobre sección, términos de búsqueda y texto oficial. Se normalizan mayúsculas, tildes y algunas variantes del vocabulario. El peso de un término es (1 + ln tf) × (1 + ln ((N + 1) / (df + 1))). Cada vector se divide por su norma L2. El índice se reconstruye al iniciar la aplicación y no guarda consultas.

La pregunta se proyecta con el mismo vocabulario e IDF. Se exige un único protocolo identificable para evitar mezclar patologías. Entre sus secciones se calcula la similitud del coseno mediante el producto escalar. Se toman hasta dos coincidencias con puntuación mínima de 0,10. El umbral se eligió para este corpus de prueba y se verifica con ejemplos positivos, consultas fuera de dominio, ambigüedades y orden de resultados. No es una medida de certeza clínica.

Un recorrido exacto de siete vectores evita infraestructura y llamadas externas de embeddings. Los vectores son léxicos. Pueden perder sinónimos desconocidos o recuperar pasajes con coincidencias superficiales. Si crece el corpus, conviene medir precisión y cobertura con preguntas etiquetadas y evaluar embeddings multilingües. El LLM Qwen mediante Spring AI y Ollama selecciona un índice o se abstiene. El servicio devuelve literalmente el texto de la sección elegida y construye su cita a partir de la fuente almacenada. El modelo no puede inventar el texto devuelto, aunque una sección válida podría ser irrelevante.

Sin candidatos o ante salida inválida se devuelve el aviso sin fuentes. Ante indisponibilidad o demora superior a 45 segundos, se devuelve 503. Resilience4j evalúa las últimas seis llamadas a partir de tres. Ninguna solicitud de triaje espera al modelo.

## ADR 03 · Avisos de escalamiento

El supuesto es una estación médica conectada a la red del sistema. GET /asistente/alertas/stream con X-API-Key y Accept: text/event-stream envía avisos SSE. El consumidor registra una alerta única por paciente en Redis. La estación recibe los últimos cien avisos y las novedades en ciclos de cinco segundos. El servidor emite un comentario SSE inmediato y otro cada 20 segundos para evitar que el proxy interrumpa la conexión tras 65 segundos sin actividad. Los comentarios no contienen datos ni cuentan como alertas. Reconectar cada quince minutos y deduplicar por id. GET /asistente/alertas expone la misma bandeja para recuperación. Se evita transmitir información identificativa a un proveedor de mensajería. No hay confirmación humana de lectura. Para una implantación clínica harían falta acuse, escalamiento alternativo y autorización por sala.
