# Tek adimda yayin: testler -> GitHub (Railway backend'i kendisi gunceller) -> Vercel.
# Bir adim hata verirse sonraki adimlara gecilmez.
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$logDir = Join-Path $root 'logs'
if (-not (Test-Path $logDir)) { New-Item -ItemType Directory -Path $logDir -Force | Out-Null }
$log = Join-Path $logDir 'publish.log'
Set-Content -Path $log -Value ("Baslangic: " + (Get-Date -Format 's')) -Encoding UTF8

function Step([string]$name, [scriptblock]$action) {
  Write-Host ''
  Write-Host ("=== " + $name + " ===") -ForegroundColor Cyan
  $global:LASTEXITCODE = 0
  & $action
  if ($LASTEXITCODE -ne 0) {
    Add-Content -Path $log -Value ("HATA: " + $name + " (kod " + $LASTEXITCODE + ")")
    throw ("DURDU: '" + $name + "' adimi hata verdi. Sonraki adimlara gecilmedi.")
  }
  Add-Content -Path $log -Value ("TAMAM: " + $name)
}

try {
  if (-not (Test-Path (Join-Path $root 'frontend\.vercel\project.json'))) {
    throw 'frontend klasoru Vercel projesine bagli degil.'
  }
  Set-Location (Join-Path $root 'frontend')
  Step '1/5 Site paketleri' { & npm.cmd install --no-audit --no-fund }
  Step '2/5 Site testleri' { & npm.cmd test }
  Set-Location $root
  Step '3/5 Backend testleri' { & powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File (Join-Path $PSScriptRoot 'test-backend.ps1') }

  # Yedek kurulduysa canliya dokunmadan once yedek alinir; alinamazsa yayin durur.
  if (Test-Path (Join-Path $env:LOCALAPPDATA 'FYNORA\yedek_kuruldu')) {
    Step 'Canli yedek' { & powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File (Join-Path $PSScriptRoot 'backup-live.ps1') -Quiet }
  }

  Step '4/5 GitHub' {
    if ((& git branch --show-current) -ne 'main') { Write-Host 'main dalinda degilsiniz.'; $global:LASTEXITCODE = 1; return }
    & git rm -q --ignore-unmatch backend/railway.json
    if ($LASTEXITCODE -ne 0) { return }
    & git add frontend backend docs scripts yayinla.bat yedekle.bat .gitignore
    if ($LASTEXITCODE -ne 0) { return }
    & git diff --cached --quiet
    if ($LASTEXITCODE -eq 1) {
      & git commit -m ('Yayin ' + (Get-Date -Format 'yyyy-MM-dd HH:mm'))
      if ($LASTEXITCODE -ne 0) { return }
    }
    & git push origin main
  }

  Set-Location (Join-Path $root 'frontend')
  Step '5/5 Vercel' { & npx.cmd --yes vercel --prod }

  Write-Host ''
  Write-Host 'SONUC: YAYINLANDI' -ForegroundColor Green
  exit 0
} catch {
  Add-Content -Path $log -Value $_.Exception.Message
  Write-Host ''
  Write-Host $_.Exception.Message -ForegroundColor Red
  exit 1
}
