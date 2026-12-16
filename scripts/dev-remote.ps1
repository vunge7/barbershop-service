# Infra de desenvolvimento (postgres, keycloak, minio) no Docker da VPS, acessível em localhost por túnel SSH.
# Uso:
#   .\scripts\dev-remote.ps1          sobe a infra na VPS e abre o túnel (deixar a janela aberta; Ctrl+C fecha o túnel)
#   .\scripts\dev-remote.ps1 -Api     o mesmo, mais a API (código local atual) na VPS em localhost:8080; ideal quando a web
#                                     (repo barbershop-saas) corre localmente: cada consulta SQL não atravessa a latência até à VPS
#   .\scripts\dev-remote.ps1 -Tunnel  só abre o túnel (infra já a correr)
#   .\scripts\dev-remote.ps1 -Down    pára tudo na VPS (os dados ficam nos volumes)
# Depois, noutras janelas: npm run dev no repo barbershop-saas   (e, sem -Api: .\mvnw spring-boot:run)
param(
    [string]$Server = 'root@184.174.39.184',
    [switch]$Api,
    [switch]$Tunnel,
    [switch]$Down
)
$ErrorActionPreference = 'Stop'

$root = git rev-parse --show-toplevel
$remoteDir = '/opt/barbershop-dev'
$compose = "docker compose -p barbershop-dev -f docker-compose.yml -f docker-compose.dev-remote.yml"
$forwards = @('-L', '5432:localhost:5432', '-L', '8180:localhost:8180', '-L', '9000:localhost:9000', '-L', '9001:localhost:9001')

if ($Down) {
    ssh $Server "cd $remoteDir && $compose stop"
    exit $LASTEXITCODE
}

if (-not $Tunnel) {
    $archive = Join-Path ([IO.Path]::GetTempPath()) 'barbershop-dev.tar'
    $fileList = Join-Path ([IO.Path]::GetTempPath()) 'barbershop-dev.files'
    Push-Location $root
    try {
        # Os ficheiros compose e o realm do Keycloak; com -Api também o projeto Maven (árvore de trabalho atual, sem target/)
        $paths = @('docker-compose.yml', 'docker-compose.dev-remote.yml', 'infra')
        if ($Api) { $paths += @('.mvn', 'mvnw', 'pom.xml', 'src', 'Dockerfile', '.dockerignore') }
        git ls-files -co --exclude-standard -- $paths | Where-Object { Test-Path $_ } |
            Set-Content -Encoding ascii $fileList
        tar -cf $archive -T $fileList
        if ($LASTEXITCODE -ne 0) { throw 'tar falhou' }
        scp -q $archive "${Server}:/tmp/barbershop-dev.tar"
        if ($LASTEXITCODE -ne 0) { throw 'scp falhou' }
    }
    finally {
        Remove-Item $archive, $fileList -ErrorAction SilentlyContinue
        Pop-Location
    }
    # Sem -Api pára uma API deixada a correr por um -Api anterior (a porta 8080 fica para a API local)
    $services = if ($Api) { '--build postgres keycloak minio api' } else { "--build postgres keycloak minio && $compose stop api" }
    $remote = @"
set -e
mkdir -p $remoteDir && rm -rf $remoteDir/src $remoteDir/backend
tar -xf /tmp/barbershop-dev.tar -C $remoteDir && rm /tmp/barbershop-dev.tar
cd $remoteDir && $compose up -d $services
"@
    ssh $Server ($remote -replace "`r", '')
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}

# A porta 8080 só é encaminhada se a API estiver a correr na VPS; caso contrário é a API local que a usa
$apiRunning = ssh $Server "docker ps -q -f name=barbershop-dev-api-1"
if ($apiRunning) { $forwards += @('-L', '8080:localhost:8080') }

Write-Host 'Túnel aberto: postgres localhost:5432, keycloak http://localhost:8180, minio http://localhost:9000 (consola :9001)'
if ($apiRunning) { Write-Host 'API da VPS em http://localhost:8080 (logs: ssh root@... docker logs -f barbershop-dev-api-1)' }
Write-Host 'Ctrl+C para fechar.'
ssh -N -o ExitOnForwardFailure=yes -o ServerAliveInterval=30 @forwards $Server
