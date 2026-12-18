# Optional vector index for the local preview. Start Docker Desktop before use.
$ErrorActionPreference = 'Stop'
$dir = Join-Path $env:LOCALAPPDATA 'CampusFix'
$file = Join-Path $dir 'vector.xml'
if (!(Test-Path -LiteralPath $dir)) { New-Item -ItemType Directory -Path $dir | Out-Null }
if (!(Test-Path -LiteralPath $file)) {
  ConvertTo-SecureString ([guid]::NewGuid().ToString('N')) -AsPlainText -Force | Export-Clixml -LiteralPath $file -NoClobber
}
$previous = $env:CAMPUS_VECTOR_KEY
try {
  $env:CAMPUS_VECTOR_KEY = [Net.NetworkCredential]::new('',(Import-Clixml -LiteralPath $file)).Password
  docker.exe compose -p campusfix -f "$PSScriptRoot\compose.yaml" up -d
  if ($LASTEXITCODE) {throw 'Could not start Qdrant.'}
} finally { $env:CAMPUS_VECTOR_KEY = $previous }
