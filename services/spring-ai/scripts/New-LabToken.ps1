param(
    [Parameter(Mandatory)]
    [ValidateRange(1, 9007199254740991)]
    [long] $AlunoId,

    [Parameter(Mandatory)]
    [ValidatePattern('^[A-Za-z0-9._-]{1,120}$')]
    [string] $Titular,

    [ValidateRange(1, 60)]
    [int] $Minutos = 30
)

$ErrorActionPreference = 'Stop'
$secret = [Text.Encoding]::UTF8.GetBytes([string]$env:AF_AUTH_JWT_SECRET)
if ($secret.Length -lt 32 -or $env:AF_AUTH_JWT_SECRET -eq 'skillpath-af-jwt-dev-secret-2026') {
    throw 'Configure AF_AUTH_JWT_SECRET com uma chave de laboratório de pelo menos 32 bytes.'
}

function ConvertTo-Base64Url([byte[]] $Bytes) {
    return [Convert]::ToBase64String($Bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}

$issuer = if ($env:AF_AUTH_ISSUER) { $env:AF_AUTH_ISSUER } else { 'skillpath-af' }
$audience = if ($env:AF_AUTH_AUDIENCE) { $env:AF_AUTH_AUDIENCE } else { 'skillpath-api' }
$payload = @{
    iss = $issuer
    aud = $audience
    sub = $Titular
    alunoId = $AlunoId
    exp = [DateTimeOffset]::UtcNow.AddMinutes($Minutos).ToUnixTimeSeconds()
    scope = 'recomendacoes:read agente:plan agente:authorize'
} | ConvertTo-Json -Compress

$header = ConvertTo-Base64Url ([Text.Encoding]::UTF8.GetBytes('{"alg":"HS256","typ":"JWT"}'))
$claims = ConvertTo-Base64Url ([Text.Encoding]::UTF8.GetBytes($payload))
$unsigned = "$header.$claims"
$signer = [Security.Cryptography.HMACSHA256]::new($secret)
try {
    $signature = ConvertTo-Base64Url ($signer.ComputeHash([Text.Encoding]::UTF8.GetBytes($unsigned)))
    "$unsigned.$signature"
} finally {
    $signer.Dispose()
}
