# Generate the Lanjuan launcher icon (yellow folder on jade tile).
# Usage: powershell -ExecutionPolicy Bypass -File tools\make-icon.ps1
# Adaptive icon foreground lives in res\drawable\ic_launcher_foreground.xml (vector);
# this script only produces the legacy bitmap ic_launcher.png for API 24/25.
# Keep this file ASCII-only: PowerShell 5 reads UTF-8 without BOM as ANSI and
# can swallow trailing newlines, merging the next statement into a comment.

$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Drawing

$Root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$Res = Join-Path $Root "res"

function New-RoundedPath([float]$x, [float]$y, [float]$w, [float]$h, [float]$r) {
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    $d = $r * 2
    $p.AddArc($x, $y, $d, $d, 180, 90)
    $p.AddArc($x + $w - $d, $y, $d, $d, 270, 90)
    $p.AddArc($x + $w - $d, $y + $h - $d, $d, $d, 0, 90)
    $p.AddArc($x, $y + $h - $d, $d, $d, 90, 90)
    $p.CloseFigure()
    return $p
}

function New-FolderFrontPath([float]$x, [float]$y, [float]$w, [float]$h, [float]$r) {
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    $p.AddLine($x, $y, $x + $w, $y)
    $p.AddLine($x + $w, $y, $x + $w, $y + $h - $r)
    $p.AddArc($x + $w - 2 * $r, $y + $h - 2 * $r, 2 * $r, 2 * $r, 0, 90)
    $p.AddLine($x + $w - $r, $y + $h, $x + $r, $y + $h)
    $p.AddArc($x, $y + $h - 2 * $r, 2 * $r, 2 * $r, 90, 90)
    $p.AddLine($x, $y + $h - $r, $x, $y)
    $p.CloseFigure()
    return $p
}

function New-Icon([int]$size) {
    $scale = 4
    $big = $size * $scale
    $unit = $big / 108.0

    $canvas = New-Object System.Drawing.Bitmap($big, $big)
    $g = [System.Drawing.Graphics]::FromImage($canvas)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $g.Clear([System.Drawing.Color]::Transparent)

    # jade rounded tile
    $bg = New-RoundedPath (6 * $unit) (6 * $unit) (96 * $unit) (96 * $unit) (21 * $unit)
    $brush = New-Object System.Drawing.Drawing2D.LinearGradientBrush(
        (New-Object System.Drawing.PointF(0, 0)),
        (New-Object System.Drawing.PointF($big, $big)),
        [System.Drawing.Color]::FromArgb(255, 0x48, 0x71, 0x60),
        [System.Drawing.Color]::FromArgb(255, 0x33, 0x57, 0x4A))
    $g.FillPath($brush, $bg)
    $brush.Dispose(); $bg.Dispose()

    # folder back panel and tab
    $dark = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(255, 216, 154, 52))
    $tab = New-RoundedPath (26 * $unit) (30 * $unit) (22 * $unit) (14 * $unit) (5 * $unit)
    $g.FillPath($dark, $tab); $tab.Dispose()
    $back = New-RoundedPath (26 * $unit) (37 * $unit) (58 * $unit) (37 * $unit) (6 * $unit)
    $g.FillPath($dark, $back); $back.Dispose()
    $dark.Dispose()

    # folder front pocket
    $frontBrush = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(255, 244, 187, 69))
    $front = New-FolderFrontPath (25 * $unit) (44 * $unit) (59 * $unit) (30 * $unit) (6 * $unit)
    $g.FillPath($frontBrush, $front); $front.Dispose()
    $frontBrush.Dispose()

    # highlight strip on the pocket
    $lipBrush = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(255, 255, 215, 126))
    $lip = New-RoundedPath (29 * $unit) (46.5 * $unit) (51 * $unit) (3.5 * $unit) (1.5 * $unit)
    $g.FillPath($lipBrush, $lip); $lip.Dispose()
    $lipBrush.Dispose()

    $g.Dispose()

    $out = New-Object System.Drawing.Bitmap($size, $size)
    $g2 = [System.Drawing.Graphics]::FromImage($out)
    $g2.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $g2.DrawImage($canvas, 0, 0, $size, $size)
    $g2.Dispose(); $canvas.Dispose()
    return $out
}

$legacy = @{ "mdpi" = 48; "hdpi" = 72; "xhdpi" = 96; "xxhdpi" = 144; "xxxhdpi" = 192 }
foreach ($key in $legacy.Keys) {
    $size = $legacy[$key]
    $dir = Join-Path $Res "mipmap-$key"
    New-Item -ItemType Directory -Path $dir -Force | Out-Null
    $icon = New-Icon $size
    $icon.Save((Join-Path $dir "ic_launcher.png"), [System.Drawing.Imaging.ImageFormat]::Png)
    $icon.Dispose()
}

Write-Host "Launcher icons written to $Res" -ForegroundColor Green
