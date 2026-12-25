# Azure Container Apps

La [demo HTTPS](https://vidacruz.agreeableglacier-cd8bde33.eastus2.azurecontainerapps.io) usa el perfil Consumption en East US 2. La raíz identifica la aplicación. Los endpoints de negocio requieren X-API-Key. Entregar la clave al evaluador por canal privado. Usar exclusivamente datos sintéticos.

## ADR 04 · Alcance de la demostración

Elegimos Container Apps por su terminación TLS y su dominio administrado. Un proxy enruta las dos APIs. Se empaquetan como contenedores independientes en una misma réplica para aprovechar la red local y limitar el consumo. Solo el puerto 8088 recibe tráfico externo. El registro Basic es privado, el administrador está deshabilitado y la identidad administrada de la aplicación tiene AcrPull. La configuración se encuentra en azure/deploy.ps1 y los dos Dockerfile auxiliares. Los manifiestos de k8s son una alternativa para AKS, no se aplicaron.

La réplica única con 2,5 vCPU y 5 GiB mantiene activos los procesos de SLA y Kafka. Consume crédito incluso sin solicitudes. La escala y el ciclo de vida de los servicios están acoplados. PostgreSQL, Redis y Kafka utilizan almacenamiento efímero en esta demo. Al reiniciar o reemplazar contenedores se pueden perder pacientes, auditoría, mensajes y proyecciones. No usar para historia clínica ni datos reales. Para producción separar servicios y usar almacenamiento duradero, backups, red privada y autorización individual. Compose utiliza volúmenes locales persistentes.

## Reproducir

Requisitos: Azure CLI autenticada en la suscripción de prueba con límite activo, PowerShell 7, Docker con las imágenes locales creadas por iniciar.ps1 y el modelo descargado. Ejecutar desde la raíz en una suscripción nueva. El despliegue consume crédito. No cambiar a pago por uso.

1. Ejecutar azure/preparar.ps1 una vez. Esperar a que el entorno indique Succeeded. La propagación de permisos puede tardar varios minutos.
2. Ejecutar azure/imagenes.ps1. Construye la imagen de CPU usando solo los archivos del modelo, sin copiar claves de Ollama. Se utilizan las etiquetas afc09a8 para triage y vector-v2 para asistente. Los parámetros Version y VersionAsistente permiten identificar sus imágenes por separado.
3. Ejecutar azure/deploy.ps1. Se crea .env.azure si no existe. Conservarlo en privado. Azure recibe los secretos y entrega la URL mediante la propiedad properties.configuration.ingress.fqdn de la aplicación vidacruz.
4. Esperar una revisión sana y probar las llamadas del README con la base HTTPS y la clave de Azure. El estado de urgencias debe rechazar las solicitudes sin clave con HTTP 401.

## Cierre

Después de la evaluación, retirar el grupo rg-vidacruz-demo desde el portal tras verificar que solo contiene recursos de la demo. Esta operación destruye todos los recursos del grupo. Detener únicamente la aplicación mantiene el coste del registro. Comprobar el saldo de la prueba y mantener el límite de gasto activo.
