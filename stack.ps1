# Builds the application outside containers. Only runtime artifacts are mounted.
param([switch]$Down)
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
$folder = Join-Path $env:LOCALAPPDATA 'CampusFix'
$secrets = Join-Path $folder 'compose.xml'
if (!(Test-Path -LiteralPath $secrets)) {
  New-Item -ItemType Directory -Force -Path $folder | Out-Null
  $values = @{}
  foreach ($key in @('db','vector')) {
    $values[$key] = ConvertTo-SecureString ([guid]::NewGuid().ToString('N')) -AsPlainText -Force
  }
  $values | Export-Clixml -LiteralPath $secrets -NoClobber
}
$config = Import-Clixml -LiteralPath $secrets
$previous = @($env:CAMPUS_DB_SECRET,$env:CAMPUS_VECTOR_KEY)
try {
  $env:CAMPUS_DB_SECRET=[Net.NetworkCredential]::new('',$config.db).Password
  $env:CAMPUS_VECTOR_KEY=[Net.NetworkCredential]::new('',$config.vector).Password
  if ($Down) {
    docker compose -f compose.app.yaml down
    if ($LASTEXITCODE) {throw 'Compose shutdown failed'}
    return
  }
  mvn -B -f backend/pom.xml package
  if ($LASTEXITCODE) {throw 'Java build failed'}
  Push-Location frontend
  try {
    if (!(Test-Path -LiteralPath node_modules/qrcode)) {
      npm.cmd ci
      if ($LASTEXITCODE) {throw 'npm ci failed'}
    }
    npm.cmd run build
    if ($LASTEXITCODE) {throw 'Frontend build failed'}
  } finally {Pop-Location}
  docker compose -f compose.app.yaml up -d --force-recreate backend frontend
  if ($LASTEXITCODE) {throw 'Compose startup failed'}
  $port = if ($env:CAMPUS_WEB_PORT) {$env:CAMPUS_WEB_PORT} else {'8080'}
  for ($i=0; $i -lt 90; $i++) {
    try {
      Invoke-RestMethod "http://127.0.0.1:$port/api/auth/csrf" -TimeoutSec 3 | Out-Null
      Write-Host "http://127.0.0.1:$port/login"
      return
    } catch { Start-Sleep -Seconds 1 }
  }
  throw 'Backend did not become ready. Check Docker Desktop logs.'
} finally {
  $env:CAMPUS_DB_SECRET,$env:CAMPUS_VECTOR_KEY = $previous
}
