param([string]$Region="eastus2",[string]$Version="afc09a8",[string]$VersionAsistente="vector-v2")
$ErrorActionPreference="Stop"
$id=az account show --query id -o tsv
$sub=az rest --url "https://management.azure.com/subscriptions/${id}?api-version=2022-12-01" | ConvertFrom-Json
if ($sub.subscriptionPolicies.spendingLimit -ne "On" -or $sub.subscriptionPolicies.quotaId -notlike "FreeTrial*") {throw "Se requiere prueba gratuita con límite"}
$g="rg-vidacruz-demo"
$reg="vida"+$id.Substring(0,8)+".azurecr.io"
$base="/subscriptions/$id/resourceGroups/$g/providers"
$identity="$base/Microsoft.ManagedIdentity/userAssignedIdentities/vida-pull"
$envId="$base/Microsoft.App/managedEnvironments/vida-env"
$path=Join-Path $PSScriptRoot "../.env.azure"
if (!(Test-Path $path)){
    @("API_KEY=$([guid]::NewGuid().ToString('N'))","DB_PASSWORD=$([guid]::NewGuid().ToString('N'))") | Set-Content $path -Encoding ascii
}
$keys=Get-Content $path -Raw | ConvertFrom-StringData
function New-VidaContainer($name,$image,$cpu,$vars,$port=0){
    $settings=@(foreach($entry in $vars.GetEnumerator()){
        if ($entry.Value -in "@db","@api") { @{name=$entry.Key;secretRef=$entry.Value.Substring(1)} }
        else { @{name=$entry.Key;value=[string]$entry.Value} }
    })
    $c=@{name=$name;image=$image;resources=@{cpu=$cpu;memory="$([math]::Round(2*$cpu,2))Gi"};env=$settings}
    if ($port) {
        $c.probes=@(foreach ($kind in "Liveness","Readiness"){
            $endpoint=$kind.ToLower()
            @{type=$kind;httpGet=@{path="/actuator/health/$endpoint";port=$port};initialDelaySeconds=45;periodSeconds=10;failureThreshold=8}
        })
    }
    return $c
}
$kafka=@{
    KAFKA_HEAP_OPTS="-Xms128m -Xmx256m";KAFKA_NODE_ID="1";KAFKA_PROCESS_ROLES="broker,controller"
    KAFKA_CONTROLLER_QUORUM_VOTERS="1@localhost:9093";KAFKA_LISTENERS="PLAINTEXT://:9092,CONTROLLER://:9093"
    KAFKA_ADVERTISED_LISTENERS="PLAINTEXT://localhost:9092";KAFKA_CONTROLLER_LISTENER_NAMES="CONTROLLER"
    KAFKA_LISTENER_SECURITY_PROTOCOL_MAP="CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT";KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR="1"
    KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR="1";KAFKA_TRANSACTION_STATE_LOG_MIN_ISR="1"
}
$java=@{API_KEY="@api";DB_PASSWORD="@db";KAFKA="localhost:9092";JAVA_TOOL_OPTIONS="-XX:ActiveProcessorCount=2 -Xmx384m"}
$cache=New-VidaContainer "redis" "redis:7-alpine" 0.10 @{DB_PASSWORD="@db"}
$cache.command=@("/bin/sh","-c")
$cache.args=@('exec redis-server --requirepass "$DB_PASSWORD" --appendonly yes')
$containers=@(
    (New-VidaContainer "proxy" "$reg/proxy:v1" 0.10 @{})
    (New-VidaContainer "postgres" "postgres:16-alpine" 0.10 @{POSTGRES_USER="vida";POSTGRES_DB="vida";POSTGRES_PASSWORD="@db"})
    $cache
    (New-VidaContainer "kafka" "apache/kafka:3.9.1" 0.40 $kafka)
    (New-VidaContainer "triage" "$reg/triage:$Version" 0.40 ($java+@{DB_URL="r2dbc:postgresql://localhost:5432/vida"}) 8080)
    (New-VidaContainer "asistente" "$reg/asistente:$VersionAsistente" 0.40 ($java+@{SERVER_PORT="8081";REDIS="localhost";OLLAMA_URL="http://localhost:11434"}) 8081)
    (New-VidaContainer "ollama" "$reg/ollama:v2" 1.0 @{})
)
$body=@{
    location=$Region
    identity=@{type="UserAssigned";userAssignedIdentities=@{$identity=@{}}}
    properties=@{
        managedEnvironmentId=$envId;workloadProfileName="Consumption"
        configuration=@{
            activeRevisionsMode="Single"
            ingress=@{external=$true;targetPort=8088;allowInsecure=$false;transport="auto"}
            registries=@(@{server=$reg;identity=$identity})
            secrets=@(@{name="api";value=$keys.API_KEY},@{name="db";value=$keys.DB_PASSWORD})
        }
        template=@{scale=@{minReplicas=1;maxReplicas=1};containers=$containers}
    }
}
$tmp=[IO.Path]::GetTempFileName()
try {
    $body | ConvertTo-Json -Depth 22 | Set-Content $tmp -Encoding ascii
    az rest --method put --url "https://management.azure.com$base/Microsoft.App/containerApps/vidacruz?api-version=2025-01-01" --body "@$tmp" --query properties.provisioningState
    if ($LASTEXITCODE) {throw "Error de despliegue"}
} finally { Remove-Item -LiteralPath $tmp }
