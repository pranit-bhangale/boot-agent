$ErrorActionPreference = "Stop"

$RootDir = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$KeyDir = Join-Path $RootDir "key"
$CertDir = Join-Path (Join-Path $RootDir "docker") "nginx\certs"

New-Item -ItemType Directory -Force -Path $KeyDir | Out-Null
New-Item -ItemType Directory -Force -Path $CertDir | Out-Null

$PrivateKey = Join-Path $KeyDir "private_key.pem"
$PublicKey = Join-Path $KeyDir "public_key.pem"
$TlsKey = Join-Path $CertDir "tls.key"
$TlsCrt = Join-Path $CertDir "tls.crt"

if (-not (Test-Path $PrivateKey)) {
    openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out $PrivateKey
    openssl rsa -pubout -in $PrivateKey -out $PublicKey
    Write-Host "Generated RSA JWT keys in $KeyDir"
}

if (-not (Test-Path $TlsKey)) {
    openssl req -x509 -nodes -newkey rsa:2048 -days 365 `
        -subj "/CN=localhost" `
        -keyout $TlsKey `
        -out $TlsCrt
    Write-Host "Generated self-signed TLS certificate in $CertDir"
}
