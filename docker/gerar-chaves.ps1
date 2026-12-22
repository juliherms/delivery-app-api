# Gera o par de chaves RSA (RS256) usado pelo JWT no docker compose local (equivalente PowerShell do gerar-chaves.sh).
# O par fica em docker\chaves\ (ignorada pelo git) e e so do compose: nunca reaproveita as chaves de src\main\resources.
#
# Uso (Windows PowerShell 5.1 ou PowerShell 7): .\docker\gerar-chaves.ps1 [-Forcar]
param([switch]$Forcar)

$ErrorActionPreference = 'Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)

$destino = 'docker/chaves'
$privada = "$destino/privateKey.pem"
$publica = "$destino/publicKey.pem"

if ((Test-Path $privada) -and (Test-Path $publica) -and ((Get-Item $privada).Length -gt 0) -and ((Get-Item $publica).Length -gt 0) -and -not $Forcar) {
    Write-Host "As chaves ja existem em $destino. Use -Forcar para gerar outro par."
    exit 0
}

# O Git for Windows traz um openssl em Program Files\Git\usr\bin, caso ele nao esteja no PATH.
$openssl = (Get-Command openssl -ErrorAction SilentlyContinue | Select-Object -First 1).Source
if (-not $openssl) {
    $candidato = Join-Path $env:ProgramFiles 'Git\usr\bin\openssl.exe'
    if (Test-Path $candidato) { $openssl = $candidato }
}
if (-not $openssl) {
    Write-Host 'openssl nao encontrado. Instale o Git for Windows (traz o openssl) ou coloque o openssl no PATH.'
    exit 1
}

New-Item -ItemType Directory -Force $destino | Out-Null
# No Windows PowerShell 5.1, o stderr de um programa nativo vira erro terminante com 'Stop' (o openssl escreve o progresso nele).
$ErrorActionPreference = 'Continue'
# genpkey gera a chave privada em PKCS#8, o formato que o SmallRye JWT aceita.
& $openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out $privada 2>$null
if ($LASTEXITCODE -ne 0) { Write-Host 'Falha ao gerar a chave privada.'; exit 1 }
& $openssl rsa -in $privada -pubout -out $publica 2>$null
if ($LASTEXITCODE -ne 0) { Write-Host 'Falha ao gerar a chave publica.'; exit 1 }

Write-Host "Chaves geradas em $destino (privateKey.pem e publicKey.pem)."
