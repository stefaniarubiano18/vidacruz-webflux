param([string]$Region="eastus2",[string]$Version="afc09a8")
$ErrorActionPreference="Stop"
$id=az account show --query id -o tsv
$sub=az rest --url "https://management.azure.com/subscriptions/${id}?api-version=2022-12-01" | ConvertFrom-Json
if ($sub.subscriptionPolicies.spendingLimit -ne "On" -or $sub.subscriptionPolicies.quotaId -notlike "FreeTrial*") {throw "Se requiere prueba gratuita con límite"}
$g="rg-vidacruz-demo"
$registry="vida"+$id.Substring(0,8)
foreach ($n in 'Microsoft.App','Microsoft.ContainerRegistry','Microsoft.ManagedIdentity','Microsoft.OperationalInsights') {
    az provider register -n $n --wait
}
az group create -g $g -l $Region --tags proyecto=vidacruz
az acr create -g $g -n $registry --sku Basic --admin-enabled false
$principal=az identity create -g $g -n vida-pull --query principalId -o tsv
$resource=az acr show -n $registry --query id -o tsv
az role assignment create --assignee-object-id $principal --assignee-principal-type ServicePrincipal --role AcrPull --scope $resource
$body=@{location=$Region;properties=@{workloadProfiles=@(@{name="Consumption";workloadProfileType="Consumption"})}}
$url="https://management.azure.com/subscriptions/$id/resourceGroups/$g/providers/Microsoft.App/managedEnvironments/vida-env?api-version=2025-01-01"
$tmp=[IO.Path]::GetTempFileName()
try {
    $body | ConvertTo-Json -Depth 10 | Set-Content $tmp -Encoding ascii
    az rest --method put --url $url --body "@$tmp" --query properties.provisioningState
} finally { Remove-Item -LiteralPath $tmp }
