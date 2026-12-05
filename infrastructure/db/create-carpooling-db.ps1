<#
.SYNOPSIS
  Creates the separate carpooling_db database and carpool_app role on the
  EXISTING dating-postgres container. Safe to run more than once.

.DESCRIPTION
  - Does NOT stop, restart, recreate or reconfigure any container.
  - Does NOT touch the dating_app database.
  - Generates a random password for carpool_app (if one is not already in
    infrastructure\.env) and stores it ONLY in infrastructure\.env (git-ignored).
  - Connects as the container's own admin user through the container's local
    socket, so the dating app's password is never read or needed.

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\infrastructure\db\create-carpooling-db.ps1
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\infrastructure\db\create-carpooling-db.ps1 -Container my-postgis
#>
param(
    # Name of the running Docker container that holds PostgreSQL + PostGIS.
    [string]$Container = 'dating-postgres'
)
$ErrorActionPreference = 'Stop'

$container = $Container
$infraDir  = Split-Path -Parent $PSScriptRoot
$envFile   = Join-Path $infraDir '.env'
$envExample= Join-Path $infraDir '.env.example'
$sqlFile   = Join-Path $PSScriptRoot '01-create-carpooling-db.sql'

function New-RandomPassword([int]$length = 32) {
    $chars = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789'.ToCharArray()
    $bytes = New-Object byte[] $length
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    $rng.GetBytes($bytes)
    $rng.Dispose()
    -join ($bytes | ForEach-Object { $chars[$_ % $chars.Length] })
}

# 1. Check that Docker is running and the container is healthy (read-only check).
$health = docker inspect --format '{{.State.Health.Status}}' $container 2>$null
if ($LASTEXITCODE -ne 0) { throw "Cannot reach Docker or container '$container'. Start Docker Desktop first." }
if ($health -ne 'healthy') { throw "Container '$container' is '$health', expected 'healthy'. Not continuing." }
Write-Host "OK: $container is healthy."

# 2. Prepare infrastructure\.env and the carpool_app password.
if (-not (Test-Path $envFile)) {
    Copy-Item $envExample $envFile
    Write-Host "Created $envFile from .env.example"
}
$envLines = Get-Content $envFile
$pwLine   = $envLines | Where-Object { $_ -match '^CARPOOL_DB_PASSWORD=' } | Select-Object -First 1
$password = if ($pwLine) { $pwLine.Substring('CARPOOL_DB_PASSWORD='.Length).Trim() } else { '' }

if ([string]::IsNullOrEmpty($password)) {
    $password = New-RandomPassword
    if ($pwLine) {
        $envLines = $envLines | ForEach-Object { if ($_ -match '^CARPOOL_DB_PASSWORD=') { "CARPOOL_DB_PASSWORD=$password" } else { $_ } }
    } else {
        $envLines += "CARPOOL_DB_PASSWORD=$password"
    }
    $utf8NoBom = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllLines($envFile, [string[]]$envLines, $utf8NoBom)
    Write-Host "Generated a new carpool_app password and saved it in infrastructure\.env"
} elseif ($password -notmatch '^[A-Za-z0-9]+$') {
    throw "CARPOOL_DB_PASSWORD must contain only letters and digits."
}

# 3. Run the SQL through stdin (password is not visible on the command line).
$sql = ("\set carpool_pw '$password'`n" + (Get-Content $sqlFile -Raw)) -replace "`r`n", "`n"
$OutputEncoding = New-Object System.Text.UTF8Encoding($false)
$sql | docker exec -i $container sh -c 'psql -X -q -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d postgres'
if ($LASTEXITCODE -ne 0) { throw "Database setup failed (psql exit code $LASTEXITCODE)." }

Write-Host ""
Write-Host "Done. carpooling_db and role carpool_app are ready."
Write-Host "Note: if carpool_app already existed, its password was NOT changed."
