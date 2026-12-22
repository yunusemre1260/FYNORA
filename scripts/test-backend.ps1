# Backend testlerini calistirir. Sifre ekrana veya loga yazilmaz. Cikti: logs\backend-test.log
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$logDir = Join-Path $root 'logs'
if (-not (Test-Path $logDir)) { New-Item -ItemType Directory -Path $logDir -Force | Out-Null }

function ConvertTo-Plain($secure) {
  $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
  try { return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr) }
  finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }
}

if ([string]::IsNullOrWhiteSpace($env:DB_PASSWORD)) {
  $secretFile = Join-Path $env:LOCALAPPDATA 'FYNORA\db.secret'
  if (Test-Path $secretFile) {
    try { $env:DB_PASSWORD = ConvertTo-Plain (ConvertTo-SecureString ((Get-Content $secretFile -Raw).Trim())) } catch { }
  }
}
if ([string]::IsNullOrWhiteSpace($env:DB_PASSWORD)) {
  $env:DB_PASSWORD = ConvertTo-Plain (Read-Host -AsSecureString 'PostgreSQL postgres sifresi')
}
if ([string]::IsNullOrWhiteSpace($env:JWT_SECRET)) {
  $env:JWT_SECRET = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
}
$env:FYNORA_SHOW_SQL = 'false'

Write-Host 'Testler calisiyor, birkac dakika surebilir. Pencereyi kapatmayin...'
Push-Location (Join-Path $root 'backend')
try {
  & cmd.exe /c 'mvnw.cmd -B test > ..\logs\backend-test.log 2>&1'
  $code = $LASTEXITCODE
} finally { Pop-Location }

Select-String -Path (Join-Path $logDir 'backend-test.log') -Pattern 'Tests run:.*Skipped: \d+\s*$', 'BUILD (SUCCESS|FAILURE)', 'COMPILATION ERROR' | Select-Object -Last 3 | ForEach-Object { Write-Host $_.Line }
if ($code -eq 0) { Write-Host 'SONUC: BASARILI' -ForegroundColor Green } else { Write-Host 'SONUC: HATA VAR' -ForegroundColor Red }
exit $code
