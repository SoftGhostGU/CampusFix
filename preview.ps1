# Windows local preview, isolated from the system MySQL service.
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
$homeDir = Join-Path $env:LOCALAPPDATA 'CampusFix'
$dataDir = Join-Path $homeDir 'mysql'
$keyFile = Join-Path $homeDir 'local.xml'
$mysql = (Get-Command mysqld.exe).Source
$arguments = @('--no-defaults', "--datadir=""$dataDir""", '--bind-address=127.0.0.1', '--port=3357', '--mysqlx=OFF')
if (!(Test-Path -LiteralPath $keyFile)) {
  if (Test-Path -LiteralPath $dataDir) { throw 'Existing data without credentials. Check LOCALAPPDATA\CampusFix.' }
  New-Item -ItemType Directory -Path $homeDir -Force | Out-Null
  $appKey = [guid]::NewGuid().ToString('N')
  $rootKey = [guid]::NewGuid().ToString('N')
  $seed = Join-Path $homeDir 'setup.sql'
  @"
ALTER USER 'root'@'localhost' IDENTIFIED BY '$rootKey';
CREATE DATABASE campusfix CHARACTER SET utf8mb4;
CREATE USER 'campusfix'@'127.0.0.1' IDENTIFIED BY '$appKey';
GRANT ALL ON campusfix.* TO 'campusfix'@'127.0.0.1';
"@ | Set-Content -Encoding ascii -LiteralPath $seed
  try {
    & $mysql --no-defaults --initialize-insecure "--datadir=$dataDir"
    if ($LASTEXITCODE) { throw 'Local database initialization failed' }
    $arguments += "--init-file=""$seed"""
    @{app=(ConvertTo-SecureString $appKey -AsPlainText -Force); root=(ConvertTo-SecureString $rootKey -AsPlainText -Force)} | Export-Clixml -LiteralPath $keyFile
  } catch { Remove-Item -LiteralPath $seed; throw }
}
function Test-CampusPort([int]$port) {
  $client = New-Object Net.Sockets.TcpClient
  try { $client.Connect('127.0.0.1',$port); return $true } catch {return $false} finally {$client.Dispose()}
}
if (!(Test-CampusPort 3357)) {
  $proc = Start-Process -FilePath $mysql -ArgumentList $arguments -WindowStyle Hidden -PassThru
  for($i=0; $i -lt 60 -and !(Test-CampusPort 3357); $i++) {Start-Sleep -Milliseconds 500}
  if ($proc.HasExited -or !(Test-CampusPort 3357)) {throw 'Check local MySQL startup in LOCALAPPDATA\CampusFix\mysql'}
}
if ($seed) {Remove-Item -LiteralPath $seed}
if (!(Test-CampusPort 8717)) {
  $aiFile = Join-Path $homeDir 'ecnu.xml'
  $vectorFile = Join-Path $homeDir 'vector.xml'
  $previous = @($env:CAMPUS_VECTOR_KEY, $env:CAMPUS_QDRANT, $env:ECNU_API_KEY, $env:DB_PASSWORD)
  try {
    if (!$env:CAMPUS_VECTOR_KEY -and (Test-Path -LiteralPath $vectorFile) -and (Test-CampusPort 6333)) {
      $env:CAMPUS_VECTOR_KEY=[Net.NetworkCredential]::new('',(Import-Clixml -LiteralPath $vectorFile)).Password
      if (!$env:CAMPUS_QDRANT) { $env:CAMPUS_QDRANT='true' }
    }
    if (!$env:ECNU_API_KEY -and (Test-Path -LiteralPath $aiFile)) {
      $env:ECNU_API_KEY=[Net.NetworkCredential]::new('',(Import-Clixml -LiteralPath $aiFile)).Password
    }
    $env:DB_PASSWORD=[Net.NetworkCredential]::new('',(Import-Clixml -LiteralPath $keyFile).app).Password
    Start-Process -FilePath (Get-Command mvn.cmd).Source -ArgumentList 'clean','spring-boot:run' -WorkingDirectory "$PSScriptRoot\backend" -WindowStyle Hidden -RedirectStandardOutput "$homeDir\server.log" -RedirectStandardError "$homeDir\server-error.log"
  } finally {
    $env:CAMPUS_VECTOR_KEY, $env:CAMPUS_QDRANT, $env:ECNU_API_KEY, $env:DB_PASSWORD = $previous
  }
}
if (!(Test-Path -LiteralPath 'frontend\node_modules\write-excel-file')) {
  Push-Location frontend
  try {
    if (Test-Path -LiteralPath node_modules) { npm.cmd install } else { npm.cmd ci }
    if ($LASTEXITCODE) { throw 'Unable to install frontend dependencies.' }
  } finally { Pop-Location }
}
if (!(Test-CampusPort 5173)) {
  Start-Process -FilePath (Get-Command node.exe).Source -ArgumentList 'node_modules/vite/bin/vite.js' -WorkingDirectory "$PSScriptRoot\frontend" -WindowStyle Hidden -RedirectStandardOutput "$homeDir\vite.log" -RedirectStandardError "$homeDir\vite-error.log"
}
Write-Host 'http://127.0.0.1:5173/'
