# Despliegue de demostración en AKS

Requiere una suscripción con capacidad disponible, un clúster AKS conectado a un registro ACR, kubectl, Azure CLI y un controlador Ingress con TLS. Estos recursos pueden generar costes. Los manifiestos son para una demostración de una réplica, con almacenamiento persistente y sin alta disponibilidad. Usar un namespace aislado y datos ficticios. Restringir acceso de red a los servicios internos.

1. Seleccionar el contexto correcto con kubectl config current-context. Crear el namespace vidacruz. Configurar DNS para el controlador, un secreto TLS vida-tls y redirección HTTPS en el controlador.
2. En la raíz ejecutar los comandos de PowerShell de abajo. Definir previamente ACR (nombre corto), PUBLIC_HOST (dominio), INGRESS_CLASS y las dos variables secretas en la sesión. Utilizar valores únicos de despliegue.
3. Verificar los pods y descargar el modelo. Probar las rutas del README reemplazando localhost por el dominio HTTPS.

```powershell
$version = git rev-parse --short HEAD
$registry = az acr show -n $env:ACR --query loginServer -o tsv
foreach ($m in 'triage','asistente') {
    az acr build -r $env:ACR -t "${m}:$version" --build-arg "MODULE=$m" .
    if ($LASTEXITCODE) { throw "Error al construir $m" }
}
kubectl create namespace vidacruz
if (!$env:API_KEY -or !$env:DB_PASSWORD) { throw "Faltan secretos" }
@{apiVersion="v1";kind="Secret";metadata=@{name="vida"};stringData=@{API_KEY=$env:API_KEY;DB_PASSWORD=$env:DB_PASSWORD}} | ConvertTo-Json -Depth 5 | kubectl -n vidacruz create -f -
Get-ChildItem k8s/*.yaml | ForEach-Object {
    (Get-Content $_ -Raw).Replace('REGISTRY',$registry).Replace('VERSION',$version).Replace('PUBLIC_HOST',$env:PUBLIC_HOST).Replace('INGRESS_CLASS',$env:INGRESS_CLASS) | kubectl -n vidacruz apply -f -
}
kubectl -n vidacruz rollout status deployment/ollama
kubectl -n vidacruz exec deployment/ollama -- ollama pull qwen2.5:1.5b
kubectl -n vidacruz get pods,ingress,pvc
```

Verificar ambos endpoints de salud desde la red interna y reproducir la demostración antes de compartir la URL. Al terminar retirar los recursos de prueba según el acuerdo con el evaluador.


