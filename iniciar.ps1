$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot
if (!(Test-Path .env)) {
    @("API_KEY=$([guid]::NewGuid().ToString('N'))","DB_PASSWORD=$([guid]::NewGuid().ToString('N'))") | Set-Content .env -Encoding ascii
}
docker compose up --build -d
exit $LASTEXITCODE
