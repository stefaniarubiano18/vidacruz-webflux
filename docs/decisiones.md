# Decisiones de arquitectura

## ADR 01 · Transacción local y publicación diferida

El registro debe funcionar aunque el asistente o Kafka estén caídos. Cada cambio y su fila de auditoría se escriben con una misma sentencia SQL. El publicador lee hasta 100 pendientes por ciclo, envía en orden y marca la confirmación. Se aísla la operación potencialmente bloqueante de KafkaTemplate en boundedElastic. La actualización condicional de escalamiento exige REGISTRADO y escalado falso. El bloqueo de fila serializa las transiciones.

Topic triaje.eventos, clave UUID del paciente. Ejemplo de valor JSON:

```json
{"id":"48179d54-4beb-4129-a902-7ff84439630a","tipo":"paciente_registrado","nivel":"CRITICO","estado":"REGISTRADO","version":1,"instante":"2026-12-24T10:00:00Z","correlacion":"d3bfaad2-6611-4032-a013-1b31519d5358"}
```

Otros tipos: paciente_en_consulta, paciente_alta, paciente_escalado. No se exponen nombre ni signos. Un fallo tras el envío puede provocar reentrega. Redis aplica una operación Lua atómica e ignora versiones repetidas o antiguas para el conteo. ALTA es terminal y el nivel es inmutable. Para reconstruir una vista perdida se requiere un grupo nuevo desde earliest, Redis vacío y conservar todo el historial en Kafka. La retención predeterminada limita esa recuperación. Un entorno productivo requeriría políticas de retención, reintento y recuperación verificadas.

## ADR 02 · Recuperación léxica y generación restringida

El corpus contiene siete secciones. Elegimos un índice léxico en memoria con expresiones por protocolo y sección, sin base vectorial externa. Es pequeño y permite auditar qué texto se ofrece al modelo. El coste es perder sinónimos y paráfrasis. El LLM local qwen2.5:1.5b mediante Ollama y Spring AI genera un índice de fragmento. El servicio acepta solo índices válidos y devuelve literalmente la sección con su fuente. Así evita texto inventado, aunque una selección válida podría ser irrelevante. Es una limitación que se debe evaluar con preguntas ambiguas.

Sin candidatos o ante salida inválida se devuelve el aviso sin fuentes. Ante indisponibilidad o demora superior a 45 segundos, se devuelve 503. Resilience4j evalúa las últimas seis llamadas a partir de tres. Ninguna solicitud de triaje espera al modelo.

## ADR 03 · Avisos de escalamiento

El supuesto es una estación médica conectada a la red del sistema. GET /asistente/alertas/stream con X-API-Key y Accept: text/event-stream envía avisos SSE. El consumidor registra una alerta única por paciente en Redis. La estación recibe los últimos cien avisos y las novedades en ciclos de cinco segundos. Reconectar cada quince minutos y deduplicar por id. GET /asistente/alertas expone la misma bandeja para recuperación. Se evita transmitir información identificativa a un proveedor de mensajería. No hay confirmación humana de lectura. Para una implantación clínica harían falta acuse, escalamiento alternativo y autorización por sala.
