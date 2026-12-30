# Canli veritabaninin ve fotograflarin yedegini bu bilgisayara alir, sonra yedegi gecici bir
# yerel veritabanina geri yukleyerek dener. Canli sistemde yalnizca OKUMA yapar.
# - Veritabani internete acilmaz; yedek Railway'in sifreli SSH baglantisi ile sunucunun icinden alinir.
# - Fotograflar Railway Bucket'tan indirilir; depo anahtarini Railway araci yalnizca indirme islemine verir.
# - Hicbir sifre istenmez, ekrana veya loga yazilmaz.
# - Railway SSH sunucusunun kimligini yayimlamaz ve sik degistirir; bu yuzden dogrulanamaz. Bizim tarafimizdan
#   sir gonderilmez, araya giren biri de anahtarimizla gercek sunucuya baglanamaz. Sahte dosya ihtimaline karsi
#   deneme yuklemesi yetkisiz bir veritabani kullanicisiyla yapilir.
# - Yedekler kisisel veri icerir: proje klasorune, OneDrive'a veya GitHub'a KONMAZ.
# -Quiet: soru sormaz (yayin sirasinda kullanilir); kurulum yapilmamissa hata verir.
param([switch]$Quiet)
$ErrorActionPreference = 'Stop'

$projectId = 'ba9b0374-25db-4c2b-ae81-98c308e1b97d'
$environmentId = '9cf2b4db-da79-41d4-8aa9-c9ed2f24b2b4'
$postgresId = '7e974b75-2ffb-4347-ae6f-d69bfeb5318c'
$backendId = 'af6476ad-820e-4ee4-a592-15744a4cd526'
$cliVersion = '5.91.2'
$keep = 14
# Bu gunden eski yedekler silinir (en yeni yedek her zaman kalir). 0: uygulanmaz.
# Silinen kullanicinin verisi yedekte kaldigi icin sure KVKK politikasiyla belirlenmelidir; bkz. docs\KVKK.md.
$maxAgeDays = 0
$maxTries = 20
$testDb = 'fynora_yedek_deneme'
$nullFile = 'NUL'

$root = Split-Path -Parent $PSScriptRoot
$base = Join-Path $env:LOCALAPPDATA 'FYNORA'
$backupDir = Join-Path $base 'yedek'
$cliDir = Join-Path $base 'railway-cli'
# Railway araci anahtari yalnizca bu klasorde arar.
$sshDir = Join-Path $env:USERPROFILE '.ssh'
$keyFile = Join-Path $sshDir 'fynora_yedek'
$ready = Join-Path $base 'yedek_kuruldu'
$logDir = Join-Path $root 'logs'
foreach ($dir in @($base, $backupDir, $cliDir, $logDir, $sshDir)) {
  if (-not (Test-Path $dir)) { New-Item -ItemType Directory -Path $dir -Force | Out-Null }
}
$log = Join-Path $logDir 'backup.log'
Set-Content -Path $log -Value ('Baslangic: ' + (Get-Date -Format 's')) -Encoding UTF8

function Say([string]$text, [string]$color = 'Gray') {
  Write-Host $text -ForegroundColor $color
  Add-Content -Path $log -Value $text
}

function Join-Arguments([string[]]$items) {
  ($items | ForEach-Object { if ($_ -match '[\s"]') { '"' + ($_ -replace '"', '\"') + '"' } else { $_ } }) -join ' '
}

# Ciktiyi bayt bayt dosyaya yazar; PowerShell yonlendirmesi ikili dosyayi bozardi.
function Invoke-ToFile([string]$exe, [string[]]$arguments, [string]$target, [int]$minutes = 15) {
  $info = New-Object System.Diagnostics.ProcessStartInfo
  $info.FileName = $exe
  $info.Arguments = Join-Arguments $arguments
  $info.UseShellExecute = $false
  $info.CreateNoWindow = $true
  $info.RedirectStandardInput = $true
  $info.RedirectStandardOutput = $true
  $info.RedirectStandardError = $true
  $process = [System.Diagnostics.Process]::Start($info)
  $process.StandardInput.Close()
  $errors = $process.StandardError.ReadToEndAsync()
  $file = [System.IO.File]::Create($target)
  try {
    $copy = $process.StandardOutput.BaseStream.CopyToAsync($file)
    if (-not $copy.Wait($minutes * 60000)) {
      $process.Kill()
      throw 'Baglanti zaman asimina ugradi.'
    }
  } finally { $file.Dispose() }
  $process.WaitForExit()
  if ($process.ExitCode -ne 0) {
    $detail = $errors.Result.Trim()
    if ($detail.Length -gt 400) { $detail = $detail.Substring(0, 400) }
    throw ('Komut hata verdi (kod ' + $process.ExitCode + '): ' + $detail)
  }
}

# Servisin SSH kullanici adini (gizli degildir) Railway'den ogrenir.
function Get-SshUser([string]$serviceId) {
  $block = Invoke-Tool { & $railway ssh config --dry-run -p $projectId -e $environmentId -s $serviceId 2>&1 | Out-String }
  if ($LASTEXITCODE -ne 0 -or $block -notmatch '(?m)^\s*User\s+([A-Za-z0-9-]+)\s*$') {
    Add-Content -Path $log -Value $block
    throw 'Railway servis bilgisi alinamadi.'
  }
  $Matches[1]
}

function Get-SshArguments([string]$serviceId, [string[]]$remote) {
  @('-T', '-F', 'none', '-i', $keyFile, '-o', 'IdentitiesOnly=yes', '-o', 'BatchMode=yes', '-o', 'ConnectTimeout=20',
    '-o', 'StrictHostKeyChecking=no', '-o', ('UserKnownHostsFile=' + $nullFile), '-o', 'LogLevel=ERROR',
    ((Get-SshUser $serviceId) + '@ssh.railway.com')) + $remote
}

function Find-Jdk([string]$tool) {
  if (-not [string]::IsNullOrWhiteSpace($env:JAVA_HOME)) {
    $path = Join-Path $env:JAVA_HOME ('bin\' + $tool + '.exe')
    if (Test-Path $path) { return $path }
  }
  $command = Get-Command ($tool + '.exe') -ErrorAction SilentlyContinue | Select-Object -First 1
  if (-not $command) { throw ('Java araci bulunamadi: ' + $tool) }
  $command.Source
}

# Tum fotograflari zip olarak indirir ve zip'i yeniden okuyarak dener; dosya sayisini doner.
function Save-Photos([string]$target) {
  $classes = Join-Path $base 'yedek-araci'
  $client = Join-Path $root 'backend\src\main\java\com\fynora\storage\S3Client.java'
  $javac = Find-Jdk 'javac'
  $java = Find-Jdk 'java'
  $output = Invoke-Tool { & $javac -encoding UTF-8 -d $classes (Join-Path $PSScriptRoot 'PhotoBackup.java') $client 2>&1 | Out-String }
  if ($LASTEXITCODE -ne 0) { Add-Content -Path $log -Value $output; throw 'Fotograf yedek araci derlenemedi.' }
  # Goreli yollar: kullanici klasorundeki Turkce harfler Java'ya bozuk gecmesin.
  Push-Location $base
  try {
    $output = Invoke-Tool { & $railway run --no-local -p $projectId -e $environmentId -s $backendId -- $java -cp 'yedek-araci' PhotoBackup ('yedek\' + (Split-Path -Leaf $target)) 2>&1 | Out-String }
  } finally { Pop-Location }
  if ($LASTEXITCODE -ne 0 -or $output -notmatch 'DOSYA=(\d+)') {
    Add-Content -Path $log -Value $output
    throw 'Fotograflar indirilemedi.'
  }
  $Matches[1]
}

function Find-PostgresBin {
  $found = Get-ChildItem -Path (Join-Path $env:ProgramFiles 'PostgreSQL') -Directory -ErrorAction SilentlyContinue |
    Where-Object { $_.Name -match '^\d+$' -and (Test-Path (Join-Path $_.FullName 'bin\pg_restore.exe')) } |
    Sort-Object { [int]$_.Name } -Descending | Select-Object -First 1
  if (-not $found) { throw 'PostgreSQL araclari bulunamadi (C:\Program Files\PostgreSQL).' }
  Join-Path $found.FullName 'bin'
}

function Get-LocalPassword {
  if (-not [string]::IsNullOrWhiteSpace($env:DB_PASSWORD)) { return $env:DB_PASSWORD }
  $secretFile = Join-Path $base 'db.secret'
  if (-not (Test-Path $secretFile)) { return $null }
  try {
    $secure = ConvertTo-SecureString ((Get-Content $secretFile -Raw).Trim())
    $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }
  } catch { return $null }
}

# Dis programin uyari yazmasi (stderr) PowerShell 5.1'de hata sayilmasin; sonuca cikis kodu karar verir.
function Invoke-Tool([scriptblock]$action) {
  $previous = $ErrorActionPreference
  $ErrorActionPreference = 'Continue'
  $global:LASTEXITCODE = 0
  try { & $action } finally { $ErrorActionPreference = $previous }
}

function Test-Restore([string]$bin, [string]$dump) {
  $password = Get-LocalPassword
  if (-not $password) { throw 'Yerel PostgreSQL sifresi bulunamadi; yedek denenemedi.' }
  $oldPassword = $env:PGPASSWORD
  $env:PGPASSWORD = $password
  $common = @('-h', 'localhost', '-p', '5432', '-U', 'postgres')
  try {
    # Bu ad yalnizca bu denemeye aittir; projenin fynora_db veritabanina dokunulmaz.
    Invoke-Tool { & (Join-Path $bin 'dropdb') @common --if-exists $testDb 2>&1 | Out-Null }
    if ($LASTEXITCODE -ne 0) { throw 'Yerel PostgreSQL calismiyor veya sifre hatali; yedek denenemedi.' }
    # Yetkisiz gecici kullanici: yedekteki hicbir komut bu bilgisayarda dosya okuyamaz veya program calistiramaz.
    $testPassword = [guid]::NewGuid().ToString('N')
    Invoke-Tool { & (Join-Path $bin 'psql') @common -d postgres -q -v ON_ERROR_STOP=1 -c "drop role if exists $testDb" -c "create role $testDb login nosuperuser nocreatedb nocreaterole password '$testPassword'" 2>&1 | Out-Null }
    if ($LASTEXITCODE -ne 0) { throw 'Deneme kullanicisi olusturulamadi.' }
    Invoke-Tool { & (Join-Path $bin 'createdb') @common -T template0 -O $testDb $testDb 2>&1 | Out-Null }
    if ($LASTEXITCODE -ne 0) { throw 'Deneme veritabani olusturulamadi.' }
    $env:PGPASSWORD = $testPassword
    $limited = @('-h', 'localhost', '-p', '5432', '-U', $testDb)
    $script:restoreOutput = Invoke-Tool { & (Join-Path $bin 'pg_restore') @limited --no-owner --no-privileges --exit-on-error -d $testDb $dump 2>&1 | Out-String }
    if ($LASTEXITCODE -ne 0) { throw 'Yedek geri yuklenemedi.' }
    $counts = Invoke-Tool { & (Join-Path $bin 'psql') @limited -d $testDb -At -c "select (select count(*) from users) || ' kullanici, ' || (select count(*) from item_reports) || ' ilan, ' || (select count(*) from categories) || ' kategori'" 2>&1 | Out-String }
    if ($LASTEXITCODE -ne 0) { throw 'Geri yuklenen veritabani okunamadi.' }
    return $counts.Trim()
  } finally {
    $env:PGPASSWORD = $password
    Invoke-Tool { & (Join-Path $bin 'dropdb') @common --if-exists $testDb 2>&1 | Out-Null }
    Invoke-Tool { & (Join-Path $bin 'psql') @common -d postgres -q -c "drop role if exists $testDb" 2>&1 | Out-Null }
    $env:PGPASSWORD = $oldPassword
  }
}

function Remove-Old([string]$filter) {
  Get-ChildItem -Path $backupDir -Filter $filter -File | Sort-Object Name -Descending |
    Select-Object -Skip $keep | Remove-Item -Force
  if ($maxAgeDays -gt 0) {
    $limit = (Get-Date).AddDays(-$maxAgeDays)
    Get-ChildItem -Path $backupDir -Filter $filter -File | Sort-Object Name -Descending |
      Select-Object -Skip 1 | Where-Object { $_.LastWriteTime -lt $limit } | Remove-Item -Force
  }
}

$temporary = @()
try {
  $bin = Find-PostgresBin
  $railway = Join-Path $cliDir 'node_modules\@railway\cli\bin\railway.exe'
  if ($Quiet -and -not (Test-Path $ready)) { throw 'Yedek kurulumu yapilmamis. Once yedekle.bat calistirin.' }

  if (-not (Test-Path $ready)) {
    Write-Host ''
    Write-Host 'ILK KURULUM (yalnizca bir kez)' -ForegroundColor Cyan
    Write-Host 'Sirayla: Railway araci kurulur, tarayicida Railway girisi istenir, bu bilgisayara ozel'
    Write-Host 'bir baglanti anahtari olusturulup Railway hesabiniza eklenir.'
    Write-Host ''
  }
  if (-not (Test-Path $railway)) {
    Say 'Railway araci kuruluyor...'
    Invoke-Tool { & npm.cmd install --prefix $cliDir --no-audit --no-fund ('@railway/cli@' + $cliVersion) | Out-Null }
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path $railway)) { throw 'Railway araci kurulamadi.' }
  }
  Invoke-Tool { & $railway whoami 2>&1 | Out-Null }
  if ($LASTEXITCODE -ne 0) {
    if ($Quiet) { throw 'Railway oturumu kapanmis. yedekle.bat calistirip yeniden giris yapin.' }
    Write-Host 'Tarayicida Railway sayfasi acilacak. Giris yapip izin verin, sonra bu pencereye donun.' -ForegroundColor Yellow
    Invoke-Tool { & $railway login }
    if ($LASTEXITCODE -ne 0) { throw 'Railway girisi tamamlanmadi.' }
  }
  if (-not (Test-Path $ready)) {
    if (-not (Test-Path $keyFile)) {
      $keyArguments = '-q -t ed25519 -N "" -C fynora-yedek -f "' + $keyFile + '"'
      $keygen = Start-Process -FilePath 'ssh-keygen' -ArgumentList $keyArguments -NoNewWindow -Wait -PassThru
      if ($keygen.ExitCode -ne 0) { throw 'Baglanti anahtari olusturulamadi.' }
    }
    # Iki adimli dogrulama aciksa arac burada kod sorabilir; cikti bu yuzden ekranda kalir.
    Invoke-Tool { & $railway ssh keys add --key fynora-yedek --name fynora-yedek }
    if ($LASTEXITCODE -ne 0) { throw 'Baglanti anahtari Railway hesabina eklenemedi.' }
  }

  $stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
  $dump = Join-Path $backupDir ('veritabani-' + $stamp + '.dump')
  $photos = Join-Path $backupDir ('dosyalar-' + $stamp + '.zip')
  $temporary = @(($dump + '.eksik'), ($photos + '.eksik'))

  Say 'Veritabani yedegi aliniyor...'
  # Railway'in SSH kapisi ara ara cevap vermiyor: yalnizca baglanti kurulamazsa bir sure yeniden denenir.
  for ($attempt = 1; ; $attempt++) {
    try {
      Invoke-ToFile 'ssh' (Get-SshArguments $postgresId @('pg_dump', '-U', 'postgres', '-d', 'railway', '-Fc', '--no-owner', '--no-privileges')) $temporary[0]
      break
    } catch {
      if ($attempt -ge $maxTries -or $_.Exception.Message -notmatch 'port 22|timed out|servis bilgisi alinamadi') { throw }
      Say ('Baglanti kurulamadi (' + $attempt + '/' + $maxTries + '), 30 saniye sonra yeniden denenecek...') 'Yellow'
      Start-Sleep -Seconds 30
    }
  }
  Say 'Fotograflar ve kanit dosyalari aliniyor...'
  $fileCount = Save-Photos $temporary[1]

  Say 'Yedek deneniyor (gecici veritabanina geri yukleme)...'
  $counts = Test-Restore $bin $temporary[0]
  Say ('Geri yukleme basarili: ' + $counts)
  Say ('Dosya yedegi acildi: ' + $fileCount + ' dosya')

  Move-Item $temporary[0] $dump
  Move-Item $temporary[1] $photos
  Remove-Old 'veritabani-*.dump'
  Remove-Old 'dosyalar-*.zip'
  if (-not (Test-Path $ready)) { Set-Content -Path $ready -Value (Get-Date -Format 's') }
  Say ('Boyut: ' + [math]::Round((Get-Item $dump).Length / 1KB) + ' KB veritabani, ' + [math]::Round((Get-Item $photos).Length / 1KB) + ' KB dosya')
  Say 'SONUC: YEDEK ALINDI VE DENENDI' 'Green'
  Write-Host ('Yer: ' + $backupDir)
  exit 0
} catch {
  Say $_.Exception.Message 'Red'
  if ($script:restoreOutput) { Add-Content -Path $log -Value $script:restoreOutput }
  Say 'SONUC: YEDEK ALINAMADI' 'Red'
  exit 1
} finally {
  foreach ($file in $temporary) { if (Test-Path $file) { Remove-Item $file -Force } }
}
