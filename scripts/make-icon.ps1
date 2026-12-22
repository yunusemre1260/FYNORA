# FYNORA kisayol ikonu uretici (frontend/public/favicon.svg temel alinmistir).
# scripts\fynora.ico dosyasini olusturur; kisayollar bu ikonu kullanir.
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

$size = 256
$bmp = New-Object System.Drawing.Bitmap $size, $size
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$g.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::AntiAliasGridFit
$g.Clear([System.Drawing.Color]::Transparent)

# Yuvarlatilmis kare (favicon'daki #0b8670 teal).
$radius = 64
$path = New-Object System.Drawing.Drawing2D.GraphicsPath
$rect = New-Object System.Drawing.Rectangle 0, 0, ($size - 1), ($size - 1)
$path.AddArc($rect.X, $rect.Y, $radius, $radius, 180, 90)
$path.AddArc($rect.Right - $radius, $rect.Y, $radius, $radius, 270, 90)
$path.AddArc($rect.Right - $radius, $rect.Bottom - $radius, $radius, $radius, 0, 90)
$path.AddArc($rect.X, $rect.Bottom - $radius, $radius, $radius, 90, 90)
$path.CloseFigure()
$teal = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(0xFF, 0x0B, 0x86, 0x70))
$g.FillPath($teal, $path)

# Beyaz "F" harfi.
$white = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::White)
$font = New-Object System.Drawing.Font 'Segoe UI', 130, ([System.Drawing.FontStyle]::Bold), ([System.Drawing.GraphicsUnit]::Pixel)
$fmt = New-Object System.Drawing.StringFormat
$fmt.Alignment = [System.Drawing.StringAlignment]::Center
$fmt.LineAlignment = [System.Drawing.StringAlignment]::Center
$textRect = New-Object System.Drawing.RectangleF 0, -12, $size, $size
$g.DrawString('F', $font, $white, $textRect, $fmt)

# Krem daire (favicon'daki #f5eee0).
$cream = New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(0xFF, 0xF5, 0xEE, 0xE0))
$g.FillEllipse($cream, 168, 160, 68, 68)

$g.Dispose()

$outPath = Join-Path $PSScriptRoot 'fynora.ico'
$icon = [System.Drawing.Icon]::FromHandle($bmp.GetHicon())
$fs = [System.IO.File]::Create($outPath)
$icon.Save($fs)
$fs.Close()
$bmp.Dispose()
Write-Host ("Ikon olusturuldu: " + $outPath)
