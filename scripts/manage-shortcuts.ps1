param(
  [Parameter(Mandatory = $true)]
  [ValidateSet('CreateDesktop', 'RemoveDesktop', 'EnableAutostart', 'DisableAutostart', 'Status')]
  [string]$Action
)
# FYNORA masaustu kisayolu ve Windows otomatik baslangic yoneticisi.
# Kisayollar wscript.exe uzerinden scripts\fynora-silent.vbs dosyasini calistirir:
# yonetici izni gerektirmez, konsol penceresi acmaz, servisler hazir olunca
# tarayici otomatik acilir. Hatalar %TEMP%\fynora-demo altindaki loglara yazilir.

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$vbs = Join-Path $root 'scripts\fynora-silent.vbs'
$icon = Join-Path $root 'scripts\fynora.ico'
$wscript = Join-Path $env:WINDIR 'System32\wscript.exe'

$desktopLnk = Join-Path ([Environment]::GetFolderPath('Desktop')) 'FYNORA.lnk'
$startupLnk = Join-Path ([Environment]::GetFolderPath('Startup')) 'FYNORA.lnk'

if ($Action -ne 'Status' -and -not (Test-Path $vbs)) {
  throw "Baslatici bulunamadi: $vbs"
}
if (-not (Test-Path $wscript)) {
  throw "wscript.exe bulunamadi: $wscript"
}

function New-FynoraShortcut([string]$lnkPath) {
  $wsh = New-Object -ComObject WScript.Shell
  $sc = $wsh.CreateShortcut($lnkPath)
  $sc.TargetPath = $wscript
  $sc.Arguments = '"' + $vbs + '"'
  $sc.WorkingDirectory = $root
  $sc.Description = 'FYNORA demo baslatici: servisleri arka planda baslatir, hazir olunca tarayiciyi acar.'
  if (Test-Path $icon) { $sc.IconLocation = "$icon,0" }
  $sc.Save()
  Write-Host ("Kisayol olusturuldu: " + $lnkPath)
}

switch ($Action) {
  'CreateDesktop' {
    New-FynoraShortcut $desktopLnk
    Write-Host 'Masaustu kisayolu hazir. Cift tiklayarak FYNORA uygulamasini baslatabilirsiniz.'
  }
  'RemoveDesktop' {
    if (Test-Path $desktopLnk) { Remove-Item $desktopLnk -Force; Write-Host ("Masaustu kisayolu kaldirildi: " + $desktopLnk) }
    else { Write-Host 'Masaustunde FYNORA kisayolu zaten yok.' }
  }
  'EnableAutostart' {
    New-FynoraShortcut $startupLnk
    Write-Host 'Otomatik baslangic etkin: Windows oturumu acildiginda FYNORA otomatik baslayacak.'
    Write-Host 'Devre disi birakmak icin: disable-autostart.bat'
  }
  'DisableAutostart' {
    if (Test-Path $startupLnk) {
      Remove-Item $startupLnk -Force
      Write-Host ("Otomatik baslangic devre disi birakildi (kaldirildi: " + $startupLnk + ")")
    } else {
      Write-Host 'Otomatik baslangic zaten devre disi (Startup klasorunde FYNORA kisayolu yok).'
    }
  }
  'Status' {
    Write-Host ("Masaustu kisayolu : " + $(if (Test-Path $desktopLnk) { "VAR (" + $desktopLnk + ")" } else { 'YOK' }))
    Write-Host ("Otomatik baslangiz: " + $(if (Test-Path $startupLnk) { "ETKIN (" + $startupLnk + ")" } else { 'DEVRE DISI' }))
    Write-Host ("Log klasoru       : " + (Join-Path $env:TEMP 'fynora-demo'))
  }
}
exit 0
