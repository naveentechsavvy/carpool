<#
.SYNOPSIS
  Fills in missing secrets in infrastructure\.env (git-ignored). Never overwrites a value
  that is already set, so it is safe to run more than once.

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\infrastructure\init-env.ps1
#>
$ErrorActionPreference = 'Stop'
$envFile    = Join-Path $PSScriptRoot '.env'
$envExample = Join-Path $PSScriptRoot '.env.example'

function New-RandomString([int]$length) {
    $chars = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789'.ToCharArray()
    $bytes = New-Object byte[] $length
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    $rng.GetBytes($bytes); $rng.Dispose()
    -join ($bytes | ForEach-Object { $chars[$_ % $chars.Length] })
}

if (-not (Test-Path $envFile)) { Copy-Item $envExample $envFile; Write-Host "Created .env from .env.example" }

$lines = [System.Collections.Generic.List[string]](Get-Content $envFile)
$exampleLines = Get-Content $envExample

# Add any variable that exists in .env.example but is missing from .env.
foreach ($ex in $exampleLines) {
    if ($ex -match '^([A-Z0-9_]+)=') {
        $name = $Matches[1]
        if (-not ($lines | Where-Object { $_ -match "^$name=" })) { $lines.Add($ex) }
    }
}

$generated = @{
    'CARPOOL_DB_PASSWORD'          = { New-RandomString 32 }
    'CARPOOL_JWT_SECRET'           = { New-RandomString 64 }
    'CARPOOL_VALKEY_PASSWORD'      = { New-RandomString 32 }
    'CARPOOL_MINIO_ROOT_USER'      = { 'carpool' + (New-RandomString 8) }
    'CARPOOL_MINIO_ROOT_PASSWORD'  = { New-RandomString 32 }
    'CARPOOL_ADMIN_PASSWORD'       = { New-RandomString 20 }
}

for ($i = 0; $i -lt $lines.Count; $i++) {
    if ($lines[$i] -match '^([A-Z0-9_]+)=\s*$') {
        $name = $Matches[1]
        if ($generated.ContainsKey($name)) {
            $lines[$i] = "$name=" + (& $generated[$name])
            Write-Host "Generated $name"
        }
    }
}

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllLines($envFile, [string[]]$lines, $utf8NoBom)
Write-Host "infrastructure\.env is ready (values are not printed)."
