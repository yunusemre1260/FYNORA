$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
# Loglar %TEMP%\fynora-demo altinda tutulur. Eski surumden kalan PID dosyalari
# (proje ici logs\demo) geriye donuk uyumluluk icin yine kontrol edilir.
# %TEMP% kisa (8.3) ad dondurebilir (or. MS9AC9~1); PowerShell bu yolda Remove-Item ile hata verir.
# Bu nedenle ayni klasorun uzun yolu kullanilir.
$logDir = Join-Path ([Environment]::GetFolderPath('LocalApplicationData')) 'Temp\fynora-demo'
if (-not (Test-Path $logDir)) { New-Item -ItemType Directory -Path $logDir -Force | Out-Null }
$legacyLogDir = Join-Path $root 'logs\demo'
$logFile = Join-Path $logDir 'launcher.log'

function Remove-Quiet([string]$path) {
  try { [System.IO.File]::Delete($path) } catch { }
}

function Write-Log([string]$msg) {
  $line = "[{0}] {1}" -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $msg
  Add-Content -Path $logFile -Value $line -Encoding UTF8
}

function Show-Dialog([string]$title, [string]$message, [string]$icon = 'Information') {
  Write-Log ("DIALOG [{0}] {1}" -f $title, ($message -replace "`r?`n", ' | '))
  if ($env:FYNORA_NO_GUI -eq '1') { Write-Host $message; return }
  try {
    Add-Type -AssemblyName System.Windows.Forms
    [System.Windows.Forms.MessageBox]::Show($message, $title, [System.Windows.Forms.MessageBoxButtons]::OK, [System.Windows.Forms.MessageBoxIcon]::$icon) | Out-Null
  } catch { Write-Host $message }
}

$messages = @()
$pidDirs = @($logDir, $legacyLogDir) | Where-Object { Test-Path $_ }
foreach ($pidDir in $pidDirs) {
foreach ($name in @('backend', 'frontend')) {
  $pidFile = Join-Path $pidDir "$name.pid"
  if (-not (Test-Path $pidFile)) {
    $messages += "$name icin kayitli PID yok (bu baslatici tarafindan baslatilmamis)."
    continue
  }
  $raw = (Get-Content $pidFile -Raw).Trim()
  $procId = 0
  if (-not [int]::TryParse($raw, [ref]$procId)) {
    $messages += "$name PID dosyasi gecersiz; dokunulmadi."
    Remove-Quiet $pidFile
    continue
  }
  $proc = Get-CimInstance Win32_Process -Filter "ProcessId=$procId" -ErrorAction SilentlyContinue
  if (-not $proc) {
    $messages += "$name zaten kapanmis (PID $procId)."
    Remove-Quiet $pidFile
    continue
  }
  $cmd = [string]$proc.CommandLine
  # Guvenlik: yalnizca bu projeye ait surec agacini kapat (PID yeniden kullanimi riskine karsi).
  if ($cmd -notmatch 'FYNORA|mvnw|spring-boot:run|vite') {
    $messages += "$name PID $procId bu demoya ait gorunmuyor; guvenlik icin kapatilmadi."
    Write-Log ("Kapatma reddedildi: " + $name + " PID=" + $procId + " cmd=" + $cmd)
    continue
  }
  Write-Log ("Durduruluyor: " + $name + " PID=" + $procId)
  & taskkill.exe /PID $procId /T /F *> $null
  $messages += "$name durduruldu (PID $procId)."
  Remove-Quiet $pidFile
}
}

$text = ($messages -join "`n")
Write-Log ("Durdurma sonucu: " + ($messages -join ' | '))
Show-Dialog 'FYNORA Durduruldu' $text
exit 0
