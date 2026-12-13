# Corre `./mvnw verify` do backend no Docker da VPS (sem Docker local).
# Envia a árvore de trabalho atual (incluindo alterações por commitar) e usa o socket Docker do host
# para o Testcontainers. Uso: .\scripts\verify-remote.ps1 [argumentos extra do Maven, ex. -Dtest=VisitServiceTest]
param(
    [string]$Server = 'root@184.174.39.184',
    [Parameter(ValueFromRemainingArguments = $true)][string[]]$MavenArgs
)
$ErrorActionPreference = 'Stop'

$root = git rev-parse --show-toplevel
$remoteDir = '/opt/barbershop-ci'
$archive = Join-Path ([IO.Path]::GetTempPath()) 'barbershop-ci.tar'
$fileList = Join-Path ([IO.Path]::GetTempPath()) 'barbershop-ci.files'

Push-Location $root
try {
    # Ficheiros versionados e novos não ignorados (respeita o .gitignore, deixa de fora target/)
    git ls-files -co --exclude-standard -- .mvn mvnw pom.xml src | Where-Object { Test-Path $_ } |
        Set-Content -Encoding ascii $fileList
    tar -cf $archive -T $fileList
    if ($LASTEXITCODE -ne 0) { throw 'tar falhou' }

    scp -q $archive "${Server}:/tmp/barbershop-ci.tar"
    if ($LASTEXITCODE -ne 0) { throw 'scp falhou' }

    # --network host + TESTCONTAINERS_HOST_OVERRIDE: os containers do Testcontainers ficam acessíveis em localhost
    # O volume barbershop-ci-m2 guarda as dependências Maven entre execuções
    # `sh ./mvnw` porque o tar do Windows não preserva o bit de execução
    $mvn = "sh ./mvnw -B verify $($MavenArgs -join ' ')".Trim()
    $remote = @"
set -e
rm -rf $remoteDir && mkdir -p $remoteDir
tar -xf /tmp/barbershop-ci.tar -C $remoteDir && rm /tmp/barbershop-ci.tar
docker run --rm --network host \
  -v /var/run/docker.sock:/var/run/docker.sock \
  -v barbershop-ci-m2:/root/.m2 \
  -v ${remoteDir}:/src -w /src \
  -e TESTCONTAINERS_HOST_OVERRIDE=localhost \
  eclipse-temurin:17-jdk $mvn
"@
    ssh $Server ($remote -replace "`r", '')
    exit $LASTEXITCODE
}
finally {
    Remove-Item $archive, $fileList -ErrorAction SilentlyContinue
    Pop-Location
}
