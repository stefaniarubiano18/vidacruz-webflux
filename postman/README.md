# Pruebas con Postman

Importa los cuatro JSON de esta carpeta en Postman Desktop. Las dos colecciones comparten los entornos Local y Azure. Ambos se distribuyen sin credenciales.

1. Selecciona **VidaCruz · Azure** para probar el despliegue o **VidaCruz · Local** después de ejecutar `./iniciar.ps1` y comprobar que `docker compose logs pull` indica que terminó la descarga.
2. En el entorno, guarda la clave en el valor local de `apiKey`. La colección agrega automáticamente la cabecera `X-API-Key`. Para Azure pide el valor al responsable por un canal privado. En el equipo del autor está en `.env.azure`. Para Docker se usa `.env`. No sincronices el valor ni exportes un entorno con claves.
3. En Collection Runner selecciona **VidaCruz · Evaluación**, una iteración, todas las carpetas y el orden original. Usa un tiempo máximo de solicitud de al menos 65 segundos. Mantén los SLA originales de 5, 10, 30, 60 y 120 minutos.
4. Al terminar, ejecuta **VidaCruz · SLA real** por separado. Deja el Runner abierto unos seis minutos. Esta colección sondea el caso crítico cada ocho segundos, espera la proyección de Kafka, comprueba que solo haya una alerta, da el alta y verifica que el flag permanece activo.

## Qué esperar

- La primera consulta sin credenciales debe devolver 401. Los casos 400, 404 y 409 son intencionales. El resultado correcto es cero aserciones fallidas.
- Se crean seis pacientes sintéticos en el flujo principal y uno en el de SLA. Al finalizar se dan de alta, por lo que siguen apareciendo en el reporte y la auditoría. No se borran los datos históricos.
- El conteo de urgencias se compara con el valor inicial. Evita cambios manuales o ejecuciones paralelas durante el recorrido. La cantidad de peticiones varía con la latencia de Kafka.
- En caso de interrupción, revisa los identificadores de los registros 201 en el Runner. Para cada paciente activo envía PATCH a `/triage/pacientes/{id}/estado` con `{"estado":"ALTA"}`.
- Para observar la transmisión de avisos en directo, abre una petición GET aparte a `{{asistente}}/asistente/alertas/stream` con las cabeceras `Accept: text/event-stream` y `X-API-Key: {{apiKey}}`. No se incluye en el recorrido automático porque es una conexión de larga duración.

Para copiar únicamente el valor de la clave de Azure desde la raíz del proyecto en el equipo del autor, sin imprimirla en la terminal, usa PowerShell y pégala únicamente en el campo local. Limpia después el portapapeles.

```powershell
((Get-Content .env.azure | Where-Object { $_ -like 'API_KEY=*' }) -split '=',2)[1] | Set-Clipboard
```
