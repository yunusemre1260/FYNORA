$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
# Loglar %TEMP%\fynora-demo altinda tutulur (proje klasoru ve OneDrive senkronizasyonu etkilenmesin).
# %TEMP% kisa (8.3) ad dondurebilir (or. MS9AC9~1); PowerShell bu yolda Remove-Item ile hata verir.
# Bu nedenle ayni klasorun uzun yolu kullanilir.
$logDir = Join-Path ([Environment]::GetFolderPath('LocalApplicationData')) 'Temp\fynora-demo'
if (-not (Test-Path $logDir)) { New-Item -ItemType Directory -Path $logDir -Force | Out-Null }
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

function Test-Port([int]$port) {
  # Vite Windows'ta yalnizca ::1 uzerinde dinleyebilir; hem IPv4 hem IPv6 loopback kontrol edilir.
  foreach ($addr in @('127.0.0.1', '::1')) {
    $client = $null
    try {
      $af = if ($addr -eq '::1') { [System.Net.Sockets.AddressFamily]::InterNetworkV6 } else { [System.Net.Sockets.AddressFamily]::InterNetwork }
      $client = New-Object System.Net.Sockets.TcpClient($af)
      $iar = $client.BeginConnect($addr, $port, $null, $null)
      if ($iar.AsyncWaitHandle.WaitOne(700)) {
        $client.EndConnect($iar)
        return $true
      }
    } catch { } finally { if ($client) { try { $client.Close() } catch { } } }
  }
  return $false
}

function Test-Http([string]$url) {
  try {
    $r = Invoke-WebRequest -UseBasicParsing -Uri $url -TimeoutSec 2
    return ($r.StatusCode -eq 200)
  } catch { return $false }
}

function Tail-Log([string]$path) {
  if (Test-Path $path) { return ((Get-Content -Path $path -Tail 40 -ErrorAction SilentlyContinue) -join "`n") }
  return '(log bulunamadi)'
}

$mutex = New-Object System.Threading.Mutex($false, 'Local\FynoraDemoLauncher')
if (-not $mutex.WaitOne(0)) {
  Show-Dialog 'FYNORA' 'FYNORA baslatma zaten devam ediyor. Lutfen bekleyin.'
  exit 0
}

try {
  Write-Log '=== FYNORA baslatma basladi ==='
  Set-Location $root

  # 1. On kosullar
  $java = Get-Command java -ErrorAction SilentlyContinue
  if (-not $java) { throw 'Java 21 bulunamadi. Lutfen Java 21 kurun.' }
  $node = Get-Command node -ErrorAction SilentlyContinue
  if (-not $node) { throw 'Node.js bulunamadi. Lutfen Node.js kurun.' }
  $npm = Get-Command npm.cmd -ErrorAction SilentlyContinue
  if (-not $npm) { $npm = Get-Command npm -ErrorAction SilentlyContinue }
  if (-not $npm) { throw 'npm bulunamadi. Lutfen Node.js kurulumunu kontrol edin.' }

  # 2. PostgreSQL
  $pgOk = $false
  for ($i = 0; $i -lt 15; $i++) { if (Test-Port 5432) { $pgOk = $true; break }; Start-Sleep -Seconds 1 }
  if (-not $pgOk) {
    Write-Log 'PostgreSQL 5432 kapali; servis baslatma deneniyor.'
    try {
      $services = Get-Service -ErrorAction SilentlyContinue | Where-Object { $_.Name -match 'postgres' -and $_.Status -eq 'Stopped' }
      foreach ($svc in $services) { try { Start-Service $svc.Name -ErrorAction Stop; Write-Log ("Servis baslatildi: " + $svc.Name) } catch { Write-Log ("Servis baslatilamadi: " + $svc.Name + " - " + $_.Exception.Message) } }
      Start-Sleep -Seconds 5
      if (Test-Port 5432) { $pgOk = $true }
    } catch { Write-Log ("PostgreSQL servis hatasi: " + $_.Exception.Message) }
  }
  if (-not $pgOk) {
    Write-Log 'PostgreSQL 5432 portunda erisilebilir degil.'
    Show-Dialog 'FYNORA - PostgreSQL Hatasi' "PostgreSQL calismiyor gorunuyor (5432).`n`nLutfen PostgreSQL servisini baslatin; ardindan tekrar deneyin.`n`nAyrintili log: $logDir" 'Error'
    exit 1
  }

  # 3. DB_PASSWORD (ortam degiskeni -> DPAPI dosyasi -> soru)
  $secretDir = Join-Path $env:LOCALAPPDATA 'FYNORA'
  if (-not (Test-Path $secretDir)) { New-Item -ItemType Directory -Path $secretDir -Force | Out-Null }
  $dbSecretFile = Join-Path $secretDir 'db.secret'
  $dbPassword = $env:DB_PASSWORD
  if ([string]::IsNullOrWhiteSpace($dbPassword)) {
    if (Test-Path $dbSecretFile) {
      try {
        $sec = ConvertTo-SecureString (Get-Content $dbSecretFile -Raw)
        $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec)
        $dbPassword = [Runtime.InteropServices.Marshal]::PtrToStringAuto($bstr)
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
      } catch { Write-Log ("DPAPI sifre okunamadi: " + $_.Exception.Message) }
    }
  }
  if ([string]::IsNullOrWhiteSpace($dbPassword)) {
    try {
      $secIn = Read-Host -AsSecureString 'PostgreSQL postgres sifresini girin (bir kez sorulur)'
      $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secIn)
      $dbPassword = [Runtime.InteropServices.Marshal]::PtrToStringAuto($bstr)
      [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
    } catch { }
  }
  if ([string]::IsNullOrWhiteSpace($dbPassword)) {
    Show-Dialog 'FYNORA - Sifre Gerekli' "PostgreSQL (postgres) sifresi bulunamadi.`n`nBir kez terminalde DB_PASSWORD ortam degiskenini ayarlayin veya bu pencereyi gorunur sekilde baslatarak sifreyi girin.`n`nLog: $logDir" 'Error'
    exit 1
  }
  if (-not [string]::IsNullOrWhiteSpace($env:DB_PASSWORD) -and -not (Test-Path $dbSecretFile)) {
    try {
      ConvertTo-SecureString $dbPassword -AsPlainText -Force | ConvertFrom-SecureString | Set-Content -Path $dbSecretFile -Encoding UTF8
      Write-Log 'DB sifresi kullanici DPAPI dosyasina kaydedildi.'
    } catch { Write-Log ("DPAPI kaydetme hatasi: " + $_.Exception.Message) }
  }
  $env:DB_PASSWORD = $dbPassword

  # 4. JWT_SECRET (kalici, ortama gore rastgele)
  $jwtFile = Join-Path $secretDir 'jwt.secret'
  $jwtSecret = $env:JWT_SECRET
  if ([string]::IsNullOrWhiteSpace($jwtSecret)) {
    if (Test-Path $jwtFile) { $jwtSecret = (Get-Content $jwtFile -Raw).Trim() }
  }
  if ([string]::IsNullOrWhiteSpace($jwtSecret)) {
    $bytes = New-Object byte[] 48
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    $rng.GetBytes($bytes); $rng.Dispose()
    $jwtSecret = [Convert]::ToBase64String($bytes)
    Set-Content -Path $jwtFile -Value $jwtSecret -Encoding UTF8
    Write-Log 'JWT_SECRET rastgele uretilip kullanici profilinde saklandi.'
  }
  $env:JWT_SECRET = $jwtSecret

  # 5. Backend
  $backendHealth = 'http://localhost:8080/api/health'
  $backendReady = Test-Http $backendHealth
  if ($backendReady) {
    Write-Log 'Backend zaten calisiyor (health 200).'
  } elseif (Test-Port 8080) {
    Write-Log '8080 portu dolu fakat health 200 degil.'
    Show-Dialog 'FYNORA - Port 8080 Kullaniliyor' "8080 portu baska bir uygulama tarafindan kullaniliyor veya backend hala basliyor.`n`nFYNORA baslaticiyi bir sure sonra tekrar deneyin; sorun surerse 8080 portunu kullanan uygulamayi kapatin.`n`nLog: $logDir" 'Error'
    exit 1
  } else {
    $outLog = Join-Path $logDir 'backend.log'
    $errLog = Join-Path $logDir 'backend.err.log'
    if (Test-Path $outLog) { Remove-Quiet $outLog }
    if (Test-Path $errLog) { Remove-Quiet $errLog }
    $mvnw = Join-Path $root 'backend\mvnw.cmd'
    $proc = Start-Process -FilePath 'cmd.exe' -ArgumentList "/c `"$mvnw`" -B -q spring-boot:run" -WorkingDirectory (Join-Path $root 'backend') -PassThru -WindowStyle Hidden -RedirectStandardOutput $outLog -RedirectStandardError $errLog
    Set-Content -Path (Join-Path $logDir 'backend.pid') -Value $proc.Id -Encoding ASCII
    Write-Log ("Backend baslatildi PID=" + $proc.Id)
  }

  # 6. Backend hazir bekle
  if (-not $backendReady) {
    $ready = $false
    for ($i = 0; $i -lt 150; $i++) {
      if (Test-Http $backendHealth) { $ready = $true; break }
      $pidFile = Join-Path $logDir 'backend.pid'
      if (Test-Path $pidFile) {
        $bpid = [int](Get-Content $pidFile -Raw).Trim()
        if (-not (Get-Process -Id $bpid -ErrorAction SilentlyContinue)) { break }
      }
      Start-Sleep -Seconds 1
    }
    if (-not $ready) {
      Write-Log ("Backend baslamadi. OutLog: " + (Tail-Log (Join-Path $logDir 'backend.log')))
      Write-Log ("Backend baslamadi. ErrLog: " + (Tail-Log (Join-Path $logDir 'backend.err.log')))
      Show-Dialog 'FYNORA - Backend Baslamadi' "Backend baslatilamadi.`n`nOlasi nedenler: veritabani sifresi hatali, 8080 portu kullanimda veya JWT ayarlari gecersiz.`n`nAyrintili loglar: $logDir\backend.log ve backend.err.log`n`nSon satirlar (backend.log):`n$(Tail-Log (Join-Path $logDir 'backend.log'))`n`nSon satirlar (backend.err.log):`n$(Tail-Log (Join-Path $logDir 'backend.err.log'))" 'Error'
      exit 1
    }
    Write-Log 'Backend hazir (health 200).'
  }

  # 7. Frontend
  $frontendUrl = 'http://localhost:5173'
  $frontendReady = Test-Http $frontendUrl
  if ($frontendReady) {
    Write-Log 'Frontend zaten calisiyor.'
  } elseif (Test-Port 5173) {
    Write-Log '5173 portu dolu fakat HTTP yanit vermiyor.'
    Show-Dialog 'FYNORA - Port 5173 Kullaniliyor' "5173 portu baska bir uygulama tarafindan kullaniliyor.`n`nLutfen 5173 portunu kullanan uygulamayi kapatin veya birkac saniye sonra tekrar deneyin.`n`nLog: $logDir" 'Error'
    exit 1
  } else {
    $frontendDir = Join-Path $root 'frontend'
    if (-not (Test-Path (Join-Path $frontendDir 'node_modules'))) {
      Write-Log 'Frontend bagimliliklari yukleniyor (npm install).'
      Push-Location $frontendDir
      try { & $npm.Source install --no-audit --no-fund *>> (Join-Path $logDir 'npm-install.log') } finally { Pop-Location }
    }
    $viteJs = Join-Path $frontendDir 'node_modules\vite\bin\vite.js'
    $outLog = Join-Path $logDir 'frontend.log'
    $errLog = Join-Path $logDir 'frontend.err.log'
    if (Test-Path $outLog) { Remove-Quiet $outLog }
    if (Test-Path $errLog) { Remove-Quiet $errLog }
    $proc = Start-Process -FilePath $node.Source -ArgumentList "`"$viteJs`" --port 5173 --strictPort" -WorkingDirectory $frontendDir -PassThru -WindowStyle Hidden -RedirectStandardOutput $outLog -RedirectStandardError $errLog
    Set-Content -Path (Join-Path $logDir 'frontend.pid') -Value $proc.Id -Encoding ASCII
    Write-Log ("Frontend baslatildi PID=" + $proc.Id)
  }

  if (-not $frontendReady) {
    $ready = $false
    for ($i = 0; $i -lt 90; $i++) {
      if ((Test-Http $frontendUrl) -or (Test-Http 'http://127.0.0.1:5173')) { $ready = $true; break }
      $pidFile = Join-Path $logDir 'frontend.pid'
      if (Test-Path $pidFile) {
        $fpid = [int](Get-Content $pidFile -Raw).Trim()
        if (-not (Get-Process -Id $fpid -ErrorAction SilentlyContinue)) { break }
      }
      Start-Sleep -Seconds 1
    }
    if (-not $ready) {
      Write-Log ("Frontend baslamadi. OutLog: " + (Tail-Log (Join-Path $logDir 'frontend.log')))
      Write-Log ("Frontend baslamadi. ErrLog: " + (Tail-Log (Join-Path $logDir 'frontend.err.log')))
      Show-Dialog 'FYNORA - Frontend Baslamadi' "Arayuz baslatilamadi.`n`nAyrintili log: $logDir\frontend.log ve frontend.err.log`n`nSon satirlar (frontend.log):`n$(Tail-Log (Join-Path $logDir 'frontend.log'))`n`nSon satirlar (frontend.err.log):`n$(Tail-Log (Join-Path $logDir 'frontend.err.log'))" 'Error'
      exit 1
    }
    Write-Log 'Frontend hazir.'
  }

  # 8. Tarayici
  if ($env:FYNORA_NO_BROWSER -ne '1') {
    try { Start-Process $frontendUrl; Write-Log 'Tarayici acildi.' } catch { Write-Log ("Tarayici acilamadi: " + $_.Exception.Message) }
  }
  Write-Log '=== FYNORA hazir ==='
  exit 0
}
catch {
  Write-Log ("BEKLENMEYEN HATA: " + $_.Exception.Message + " | " + $_.ScriptStackTrace)
  Show-Dialog 'FYNORA - Beklenmeyen Hata' "FYNORA baslatilirken beklenmeyen bir hata olustu.`n`n$($_.Exception.Message)`n`nAyrintili log: $logDir\launcher.log" 'Error'
  exit 1
}
finally {
  try { $mutex.ReleaseMutex() } catch { }
}
