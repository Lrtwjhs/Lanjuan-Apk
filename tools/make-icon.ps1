# Draw the Lanjuan launcher icon in code: an open book under a cloud outline.
# The cloud is stroke only (no fill), matching the "juan" (scroll/cloud) idea.
# Usage: powershell -ExecutionPolicy Bypass -File tools\make-icon.ps1
# Outputs:
#   res\mipmap-*\ic_launcher.png             legacy icon (48/72/96/144/192 px)
#   res\mipmap-*\ic_launcher_foreground.png  adaptive foreground (108/162/216/324/432 px)
#   build\icon-preview.png                   512 px preview for review
# Keep this file ASCII-only: PowerShell 5 reads UTF-8 without BOM as ANSI and may
# swallow trailing newlines, merging the next statement into a comment.

$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Drawing

$Root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$Res = Join-Path $Root "res"
$Build = Join-Path $Root "build"
if (-not (Test-Path $Build)) {
    New-Item -ItemType Directory -Path $Build -Force | Out-Null
}

$paper = [System.Drawing.ColorTranslator]::FromHtml("#FDFBEC")
$ink = [System.Drawing.ColorTranslator]::FromHtml("#2E3B34")
$gold = [System.Drawing.ColorTranslator]::FromHtml("#B08A3E")

# Artwork is authored in a 108 x 108 space (the adaptive icon viewport).
# Content box: x 24..84, y 22.8..86.5
$contentW = 60.0
$contentH = 63.7
$contentX = 24.0
$contentY = 22.8

function New-CloudPath {
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    $p.StartFigure()
    $p.AddBezier(38, 48, 29, 48, 25.5, 42.5, 30.5, 37.5)
    $p.AddBezier(30.5, 37.5, 26.5, 30.5, 34.5, 26.5, 40.8, 29.8)
    $p.AddBezier(40.8, 29.8, 43.5, 22.8, 54, 22.8, 57, 29.6)
    $p.AddBezier(57, 29.6, 64, 24.5, 72, 29.5, 70, 34.6)
    $p.AddBezier(70, 34.6, 77.5, 35.5, 78, 44, 71, 46.6)
    $p.AddBezier(71, 46.6, 68.5, 47.8, 66, 48, 62.5, 48)
    $p.AddLine(62.5, 48, 38, 48)
    $p.CloseFigure()
    return $p
}

function New-BookPath {
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    # left page
    $p.StartFigure()
    $p.AddBezier(54, 64, 45, 61, 34, 58, 24, 57.5)
    $p.AddBezier(24, 57.5, 23, 65, 24, 72, 26, 79)
    $p.AddBezier(26, 79, 35, 84, 46, 86, 54, 86.5)
    $p.AddLine(54, 86.5, 54, 64)
    $p.CloseFigure()
    # right page
    $p.StartFigure()
    $p.AddBezier(54, 64, 63, 61, 74, 58, 84, 57.5)
    $p.AddBezier(84, 57.5, 85, 65, 84, 72, 82, 79)
    $p.AddBezier(82, 79, 73, 84, 62, 86, 54, 86.5)
    $p.CloseFigure()
    return $p
}

$cloudPath = New-CloudPath
$bookPath = New-BookPath

function Draw-Glyph($g, [double]$scale, [double]$dx, [double]$dy) {
    $state = $g.Save()
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $g.TranslateTransform([float]$dx, [float]$dy)
    $g.ScaleTransform([float]$scale, [float]$scale)

    $cloudPen = New-Object System.Drawing.Pen($gold, 2.6)
    $cloudPen.LineJoin = [System.Drawing.Drawing2D.LineJoin]::Round
    $cloudPen.StartCap = [System.Drawing.Drawing2D.LineCap]::Round
    $cloudPen.EndCap = [System.Drawing.Drawing2D.LineCap]::Round
    $g.DrawPath($cloudPen, $cloudPath)
    $cloudPen.Dispose()

    $bookPen = New-Object System.Drawing.Pen($ink, 2.6)
    $bookPen.LineJoin = [System.Drawing.Drawing2D.LineJoin]::Round
    $bookPen.StartCap = [System.Drawing.Drawing2D.LineCap]::Round
    $bookPen.EndCap = [System.Drawing.Drawing2D.LineCap]::Round
    $g.DrawPath($bookPen, $bookPath)
    $bookPen.Dispose()

    $g.Restore($state)
}

$density = [ordered]@{
    "mdpi" = 1.0; "hdpi" = 1.5; "xhdpi" = 2.0; "xxhdpi" = 3.0; "xxxhdpi" = 4.0
}

foreach ($key in $density.Keys) {
    $factor = $density[$key]
    $dir = Join-Path $Res "mipmap-$key"
    New-Item -ItemType Directory -Path $dir -Force | Out-Null

    # legacy icon: paper background, artwork fitted to the square
    $size = [int][math]::Round(48 * $factor)
    $legacy = New-Object System.Drawing.Bitmap($size, $size)
    $g1 = [System.Drawing.Graphics]::FromImage($legacy)
    $g1.Clear($paper)
    $scale1 = $size * 0.84 / $contentH
    $dx1 = ($size - $contentW * $scale1) / 2 - $contentX * $scale1
    $dy1 = ($size - $contentH * $scale1) / 2 - $contentY * $scale1
    Draw-Glyph $g1 $scale1 $dx1 $dy1
    $g1.Dispose()
    $legacy.Save((Join-Path $dir "ic_launcher.png"), [System.Drawing.Imaging.ImageFormat]::Png)
    $legacy.Dispose()

    # adaptive foreground: transparent, authored space maps to the full viewport
    $foreSize = [int][math]::Round(108 * $factor)
    $fore = New-Object System.Drawing.Bitmap($foreSize, $foreSize)
    $g2 = [System.Drawing.Graphics]::FromImage($fore)
    $g2.Clear([System.Drawing.Color]::Transparent)
    Draw-Glyph $g2 ($foreSize / 108.0) 0 0
    $g2.Dispose()
    $fore.Save((Join-Path $dir "ic_launcher_foreground.png"), [System.Drawing.Imaging.ImageFormat]::Png)
    $fore.Dispose()
}

# 512 px preview for review
$preview = New-Object System.Drawing.Bitmap(512, 512)
$g3 = [System.Drawing.Graphics]::FromImage($preview)
$g3.Clear($paper)
Draw-Glyph $g3 (512.0 / 108.0) 0 0
$g3.Dispose()
$preview.Save((Join-Path $Build "icon-preview.png"), [System.Drawing.Imaging.ImageFormat]::Png)
$preview.Dispose()

$cloudPath.Dispose()
$bookPath.Dispose()

Write-Host "Launcher icons written to $Res" -ForegroundColor Green
Write-Host "Preview: $(Join-Path $Build 'icon-preview.png')" -ForegroundColor Green
