# Build Lanjuan launcher icon bitmaps from tools\icon-source.jpg (handscroll + cloud art).
# Usage: powershell -ExecutionPolicy Bypass -File tools\make-icon.ps1
# Outputs:
#   res\mipmap-*\ic_launcher.png             legacy icon (48/72/96/144/192 px)
#   res\mipmap-*\ic_launcher_foreground.png  adaptive foreground (108/162/216/324/432 px)
# Keep this file ASCII-only: PowerShell 5 reads UTF-8 without BOM as ANSI and may
# swallow trailing newlines, merging the next statement into a comment.

$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Drawing

$Root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$Res = Join-Path $Root "res"
$Source = Join-Path $Root "tools\icon-source.jpg"

if (-not (Test-Path $Source)) {
    throw "Missing icon source: $Source"
}

$density = [ordered]@{
    "mdpi" = 1.0; "hdpi" = 1.5; "xhdpi" = 2.0; "xxhdpi" = 3.0; "xxxhdpi" = 4.0
}

$master = [System.Drawing.Image]::FromFile($Source)
foreach ($key in $density.Keys) {
    $factor = $density[$key]
    $dir = Join-Path $Res "mipmap-$key"
    New-Item -ItemType Directory -Path $dir -Force | Out-Null

    $legacySize = [int][math]::Round(48 * $factor)
    $legacy = New-Object System.Drawing.Bitmap($legacySize, $legacySize)
    $g1 = [System.Drawing.Graphics]::FromImage($legacy)
    $g1.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $g1.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $g1.DrawImage($master, 0, 0, $legacySize, $legacySize)
    $g1.Dispose()
    $legacy.Save((Join-Path $dir "ic_launcher.png"), [System.Drawing.Imaging.ImageFormat]::Png)
    $legacy.Dispose()

    $foreSize = [int][math]::Round(108 * $factor)
    $fore = New-Object System.Drawing.Bitmap($foreSize, $foreSize)
    $g2 = [System.Drawing.Graphics]::FromImage($fore)
    $g2.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $g2.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $g2.DrawImage($master, 0, 0, $foreSize, $foreSize)
    $g2.Dispose()
    $fore.Save((Join-Path $dir "ic_launcher_foreground.png"), [System.Drawing.Imaging.ImageFormat]::Png)
    $fore.Dispose()
}
$master.Dispose()

Write-Host "Launcher icons written to $Res" -ForegroundColor Green
