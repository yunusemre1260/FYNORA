# Canli uygulamanin veritabanina en yetkili kullanici (postgres) yerine yalnizca kendi tablolarina
# erisebilen "fynora_app" kullanicisiyla baglanmasini saglar.
# - Once canli yedek alinir. Hicbir kayit silinmez veya degistirilmez.
# - Sifre bu bilgisayarda rastgele uretilir; ekrana, loga veya dosyaya yazilmaz, yalnizca Railway'e verilir.
#   Veritabanina sifrenin kendisi degil, geri cevrilemeyen dogrulama ozeti (SCRAM) gonderilir.
# - Uygulama yeni kullaniciyla acilmazsa eski ayara kendiliginden donulur.
# -Undo: elle geri donus. -SkipBackup: az once yedek alindiysa.
param([switch]$Undo, [switch]$SkipBackup)
$ErrorActionPreference = 'Stop'
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12

$projectId = 'ba9b0374-25db-4c2b-ae81-98c308e1b97d'
$environmentId = '9cf2b4db-da79-41d4-8aa9-c9ed2f24b2b4'
$postgresId = '7e974b75-2ffb-4347-ae6f-d69bfeb5318c'
$backendId = 'af6476ad-820e-4ee4-a592-15744a4cd526'
$probeUrl = 'https://backend-production-eaeb9fd5.up.railway.app/api/categories'
$waitMinutes = 10
$role = 'fynora_app'

$root = Split-Path -Parent $PSScriptRoot
$railway = Join-Path $env:LOCALAPPDATA 'FYNORA\railway-cli\node_modules\@railway\cli\bin\railway.exe'
$keyFile = Join-Path $env:USERPROFILE '.ssh\fynora_yedek'
$nullFile = 'NUL'
$log = Join-Path $root 'logs\db-user.log'
Set-Content -Path $log -Value ('Baslangic: ' + (Get-Date -Format 's')) -Encoding UTF8

function Say([string]$text, [string]$color = 'Gray') {
  Write-Host $text -ForegroundColor $color
  Add-Content -Path $log -Value $text
}

# Girdiyi bayt olarak verir: PowerShell 5.1 aksi halde satir sonu veya BOM ekleyip sifreyi bozabilir.
function Invoke-WithInput([string]$exe, [string]$arguments, [string]$text, [int]$seconds = 90) {
  $info = New-Object System.Diagnostics.ProcessStartInfo
  $info.FileName = $exe
  $info.Arguments = $arguments
  $info.UseShellExecute = $false
  $info.CreateNoWindow = $true
  $info.RedirectStandardInput = $true
  $info.RedirectStandardOutput = $true
  $info.RedirectStandardError = $true
  $process = [System.Diagnostics.Process]::Start($info)
  $output = $process.StandardOutput.ReadToEndAsync()
  $errors = $process.StandardError.ReadToEndAsync()
  $bytes = (New-Object System.Text.UTF8Encoding($false)).GetBytes($text)
  $process.StandardInput.BaseStream.Write($bytes, 0, $bytes.Length)
  $process.StandardInput.BaseStream.Flush()
  $process.StandardInput.BaseStream.Close()
  if (-not $process.WaitForExit($seconds * 1000)) { $process.Kill(); throw 'Baglanti zaman asimina ugradi.' }
  $process.WaitForExit()
  if ($process.ExitCode -ne 0) {
    $detail = $errors.Result.Trim()
    if ($detail.Length -gt 400) { $detail = $detail.Substring(0, 400) }
    throw ('Komut hata verdi (kod ' + $process.ExitCode + '): ' + $detail)
  }
  $output.Result.Trim()
}

function Get-SshUser {
  $block = Invoke-WithInput $railway "ssh config --dry-run -p $projectId -e $environmentId -s $postgresId" ''
  if ($block -notmatch '(?m)^\s*User\s+([A-Za-z0-9-]+)\s*$') { throw 'Railway servis bilgisi alinamadi.' }
  $Matches[1]
}

function Invoke-Sql([string]$sql) {
  $arguments = '-T -F none -i "' + $keyFile + '" -o IdentitiesOnly=yes -o BatchMode=yes -o ConnectTimeout=20' +
    ' -o StrictHostKeyChecking=no -o UserKnownHostsFile=' + $nullFile + ' -o LogLevel=ERROR ' +
    $script:sshUser + '@ssh.railway.com psql -U postgres -d railway -X -q -A -t -v ON_ERROR_STOP=1'
  Invoke-WithInput 'ssh' $arguments $sql
}

# Deger komut satirinda gorunmez, standart girdiden verilir. Son degisken yazilinca tek bir dagitim baslar.
function Set-Variables([string]$user, [string]$password) {
  $target = "-p $projectId -e $environmentId -s $backendId --json"
  Invoke-WithInput $railway "variable set SPRING_DATASOURCE_USERNAME --stdin --skip-deploys $target" $user | Out-Null
  Invoke-WithInput $railway "variable set SPRING_DATASOURCE_PASSWORD --stdin $target" $password | Out-Null
}

function New-RandomBytes([int]$count) {
  $bytes = New-Object byte[] $count
  $generator = [System.Security.Cryptography.RandomNumberGenerator]::Create()
  try { $generator.GetBytes($bytes) } finally { $generator.Dispose() }
  , $bytes
}

function Get-Hmac([byte[]]$key, [byte[]]$data) {
  $hmac = New-Object System.Security.Cryptography.HMACSHA256
  $hmac.Key = $key
  try { , $hmac.ComputeHash($data) } finally { $hmac.Dispose() }
}

# PostgreSQL'in kendi sakladigi bicim (RFC 5802): SCRAM-SHA-256$tur:tuz$StoredKey:ServerKey
function Get-ScramVerifier([string]$password) {
  $rounds = 4096
  $ascii = [System.Text.Encoding]::ASCII
  $salt = New-RandomBytes 16
  $hmac = New-Object System.Security.Cryptography.HMACSHA256
  $hmac.Key = $ascii.GetBytes($password)
  $block = $hmac.ComputeHash([byte[]]($salt + [byte[]](0, 0, 0, 1)))
  $salted = [byte[]]$block.Clone()
  for ($i = 1; $i -lt $rounds; $i++) {
    $block = $hmac.ComputeHash($block)
    for ($j = 0; $j -lt 32; $j++) { $salted[$j] = $salted[$j] -bxor $block[$j] }
  }
  $hmac.Dispose()
  $sha = [System.Security.Cryptography.SHA256]::Create()
  $stored = $sha.ComputeHash([byte[]](Get-Hmac $salted $ascii.GetBytes('Client Key')))
  $sha.Dispose()
  $server = Get-Hmac $salted $ascii.GetBytes('Server Key')
  'SCRAM-SHA-256$' + $rounds + ':' + [Convert]::ToBase64String($salt) + '$' +
    [Convert]::ToBase64String($stored) + ':' + [Convert]::ToBase64String($server)
}

# Uygulama beklenen kullaniciyla bagli mi ve veritabanindan veri dondurebiliyor mu?
function Wait-AppUser([string]$expected) {
  $deadline = (Get-Date).AddMinutes($waitMinutes)
  while ((Get-Date) -lt $deadline) {
    Start-Sleep -Seconds 15
    try {
      $status = [int](Invoke-WebRequest -Uri $probeUrl -UseBasicParsing -TimeoutSec 30).StatusCode
      $users = Invoke-Sql "select coalesce(string_agg(distinct usename, ','), '-') from pg_stat_activity where datname = 'railway' and client_addr is not null and application_name like 'PostgreSQL JDBC%';"
      Write-Host ('  bekleniyor... sunucu ' + $status + ', baglanan: ' + $users)
      if ($status -eq 200 -and $users -eq $expected) { return $true }
    } catch { Write-Host '  bekleniyor... sunucu yeniden basliyor' }
  }
  $false
}

function Restore-Previous {
  Say 'Eski ayara donuluyor...' 'Yellow'
  Set-Variables '${{Postgres.PGUSER}}' '${{Postgres.PGPASSWORD}}'
  if (-not (Wait-AppUser 'postgres')) { throw 'Eski ayar yazildi ama sunucu henuz dogrulanamadi. Railway ekranindan kontrol edin.' }
  Invoke-Sql "alter role $role nologin;" | Out-Null
  Say 'Eski ayara donuldu; uygulama calisiyor.' 'Green'
}

$changed = $false
try {
  if (-not (Test-Path $railway)) { throw 'Railway araci bulunamadi. Once yedekle.bat calistirin.' }
  $script:sshUser = Get-SshUser
  if ((Invoke-Sql 'select 1;') -ne '1') { throw 'Canli veritabanina baglanilamadi.' }
  Say 'TAMAM: Canli veritabani baglantisi'

  if ($Undo) {
    Restore-Previous
    Say 'SONUC: GERI ALINDI' 'Green'
    exit 0
  }

  if (-not $SkipBackup) {
    & powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File (Join-Path $PSScriptRoot 'backup-live.ps1') -Quiet
    if ($LASTEXITCODE -ne 0) { throw 'Yedek alinamadi; hicbir sey degistirilmedi.' }
    Say 'TAMAM: Canli yedek'
  }

  $password = [BitConverter]::ToString((New-RandomBytes 32)).Replace('-', '').ToLowerInvariant()
  $verifier = Get-ScramVerifier $password
  $sql = (Get-Content -Path (Join-Path $PSScriptRoot 'limit-db-user.sql') -Raw).Replace('@@VERIFIER@@', $verifier)
  $check = Invoke-Sql $sql
  if ($check -notmatch 'YETKI_TAMAM') { throw 'Kullanici denetimi tamamlanamadi; uygulama ayari degistirilmedi.' }
  Say 'TAMAM: Sinirli kullanici acildi ve yetkisi denendi'

  $changed = $true
  Set-Variables $role $password
  $password = $null
  Say 'TAMAM: Uygulama ayari yazildi, sunucu yeniden basliyor (birkac dakika)'
  if (-not (Wait-AppUser $role)) { throw 'Uygulama yeni kullaniciyla acilamadi.' }
  Say 'TAMAM: Uygulama sinirli kullaniciyla calisiyor'
  Say 'SONUC: BASARILI' 'Green'
  exit 0
} catch {
  Say $_.Exception.Message 'Red'
  if ($changed) {
    try { Restore-Previous; Say 'SONUC: BASARISIZ, ESKI AYARA DONULDU' 'Red' }
    catch { Say $_.Exception.Message 'Red'; Say 'SONUC: BASARISIZ, GERI DONUS DOGRULANAMADI' 'Red' }
  } else { Say 'SONUC: BASARISIZ, CANLI AYAR DEGISMEDI' 'Red' }
  exit 1
}
