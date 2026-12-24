# VidaCruz · Paso 1

El módulo triage implementa la clasificación RN-01 del ejercicio. No es un sistema validado para uso clínico.

Con Java 21 y Maven 3.9, ejecutar `mvn test` desde la raíz. En este equipo también se puede ejecutar `.\probar.cmd` desde esta carpeta con las herramientas locales preparadas en work.

## Cómo leer el código

1. Abrir NivelTest.java. Cada fila incluye caso, frecuencia cardíaca, presión sistólica, SpO2, temperatura, dolor, Glasgow, queja y resultado esperado.
2. Seguir E2 en Nivel.java. La saturación de 91 determina URGENTE antes de evaluar la frecuencia de 95.
3. Comparar E5 y Prioridad. Interpretamos el nivel 5 como una especialización del 4. Solo se revisa la lista administrativa tras descartar los niveles 1 a 3. Se ignoran mayúsculas y espacios externos.
4. La diastólica y la edad deben validarse al registrar al paciente. No intervienen en RN-01. La función presupone entradas válidas.

## Próxima entrega parcial

Implementar POST /triage/pacientes con WebFlux, validación y PostgreSQL mediante R2DBC. Guardar paciente, auditoría y evento pendiente en una transacción. Probar que un dato inválido produce 400 y no deja registros. Después publicar los eventos pendientes en Kafka y comprobar la recuperación ante fallos.
