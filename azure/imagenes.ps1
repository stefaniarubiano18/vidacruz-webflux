param([string]$Region="eastus2",[string]$Version="afc09a8",[string]$VersionAsistente="vector-v2")
$ErrorActionPreference="Stop"
$id=az account show --query id -o tsv
$sub=az rest --url "https://management.azure.com/subscriptions/${id}?api-version=2022-12-01" | ConvertFrom-Json
if ($sub.subscriptionPolicies.spendingLimit -ne "On" -or $sub.subscriptionPolicies.quotaId -notlike "FreeTrial*") {throw "Se requiere prueba gratuita con límite"}
$g="rg-vidacruz-demo"
$PSNativeCommandUseErrorActionPreference=$true
$registry="vida"+$id.Substring(0,8)
$hostName="$registry.azurecr.io"
az acr login -n $registry
foreach ($module in "triage","asistente"){
    $image=docker compose images -q $module
    if (!$image) {throw "Iniciar Compose antes de empaquetar"}
    $tag=if ($module -eq "asistente") {$VersionAsistente} else {$Version}
    docker tag $image "$hostName/${module}:$tag"
    docker push "$hostName/${module}:$tag"
}
$ctx=New-Item -ItemType Directory -Path (Join-Path ([IO.Path]::GetTempPath()) ([guid]::NewGuid().ToString()))
$ollama=docker compose ps -q ollama
docker cp "${ollama}:/root/.ollama/models" "$ctx/models"
docker build -t "$hostName/ollama:v2" -f azure/ollama.Dockerfile $ctx.FullName
docker push "$hostName/ollama:v2"
docker build -t "$hostName/proxy:v1" -f azure/proxy.Dockerfile azure
docker push "$hostName/proxy:v1"
