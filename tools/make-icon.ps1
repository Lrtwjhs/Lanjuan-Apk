# Draw the Lanjuan launcher icon in code: an open book under a flowing cloud line.
# The cloud is stroke only (no fill). Book is auto-shrunk inside the viewport.
# Usage: powershell -ExecutionPolicy Bypass -File tools\make-icon.ps1
# Outputs:
#   res\mipmap-*\ic_launcher.png             legacy icon (48/72/96/144/192 px)
#   res\mipmap-*\ic_launcher_foreground.png  adaptive foreground (108/162/216/324/432 px)
#   build\icon-preview.png                   selected variant, 512 px
#   build\icon-variants.png                  A/B/C cloud variants for review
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

# variant A/A1/A2/A3/B/C, see New-CloudPath
$Variant = "A"

$paper = [System.Drawing.ColorTranslator]::FromHtml("#FFFFFF")
$ink = [System.Drawing.ColorTranslator]::FromHtml("#2E3B34")
$gold = [System.Drawing.ColorTranslator]::FromHtml("#B08A3E")

# Artwork is authored in a 108 x 108 space (the adaptive icon viewport).
# The book keeps its original shape but is scaled to 86% around its own center.
$bookScale = 0.86
$bookCenterX = 54.0
$bookCenterY = 72.0

function New-CloudPath([string]$name) {
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    switch ($name) {
        "A" {
            # layered drifting strokes, asymmetric lengths
            $p.StartFigure()
            $p.AddBezier(20, 38, 26, 29, 37, 27, 43, 33)
            $p.AddBezier(43, 33, 47, 37, 54, 37, 58, 32)
            $p.StartFigure()
            $p.AddBezier(26, 46, 33, 39, 42, 39, 47, 44)
            $p.StartFigure()
            $p.AddBezier(52, 45, 58, 41, 66, 41, 71, 45.5)
        }
        "A1" {
            # two long stacked sweeps, floating high
            $p.StartFigure()
            $p.AddBezier(24, 39, 31, 29, 45, 26, 56, 29.5)
            $p.AddBezier(56, 29.5, 64, 32, 73, 30, 80, 35)
            $p.StartFigure()
            $p.AddBezier(31, 47, 37, 42.5, 44, 41.5, 50, 44)
        }
        "A2" {
            # one long undulating line across the full width
            $p.StartFigure()
            $p.AddBezier(25, 42, 32, 31, 46, 26.5, 57, 30)
            $p.AddBezier(57, 30, 65, 32.5, 74, 30, 81, 36)
        }
        "A3" {
            # three short arcs, balanced left to right
            $p.StartFigure()
            $p.AddBezier(28, 38, 35, 30, 44, 29, 50, 34)
            $p.StartFigure()
            $p.AddBezier(54, 34, 60, 29, 68, 29, 73, 35)
            $p.StartFigure()
            $p.AddBezier(44, 45, 50, 41, 56, 41, 60, 45)
        }
        "B" {
            # wide, flat-bottomed cloud outline
            $p.StartFigure()
            $p.AddBezier(19, 44, 21, 34, 31, 30, 37, 35)
            $p.AddBezier(37, 35, 39, 28, 50, 26, 54, 32)
            $p.AddBezier(54, 32, 58, 26, 70, 27, 72, 34)
            $p.AddBezier(72, 34, 80, 34, 86, 39, 83.5, 44.5)
            $p.AddLine(83.5, 44.5, 19, 44)
            $p.CloseFigure()
        }
        "C" {
            # single calligraphic sweep
            $p.StartFigure()
            $p.AddBezier(20, 42, 25, 32, 36, 27, 44, 31)
            $p.AddBezier(44, 31, 50, 34, 55, 34, 58, 30)
            $p.AddBezier(58, 30, 62, 25, 72, 24, 78, 30)
            $p.AddBezier(78, 30, 82, 34, 82, 40, 78, 42.5)
        }
    }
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

    # shrink around the book center, keeping the authored coordinates for the cloud
    $m = New-Object System.Drawing.Drawing2D.Matrix
    $m.Translate([float]$bookCenterX, [float]$bookCenterY)
    $m.Scale([float]$bookScale, [float]$bookScale)
    $m.Translate([float]-$bookCenterX, [float]-$bookCenterY, [System.Drawing.Drawing2D.MatrixOrder]::Append)
    $p.Transform($m)
    $m.Dispose()
    return $p
}

$bookPath = New-BookPath

# Union bounds of cloud + book in authored space, used for optical centering.
function Measure-Art([string]$cloudVariant) {
    $cloud = New-CloudPath $cloudVariant
    $bounds = $cloud.GetBounds()
    $bounds = [System.Drawing.RectangleF]::Union($bounds, $bookPath.GetBounds())
    $cloud.Dispose()
    return $bounds
}

function Draw-Glyph($g, [double]$scale, [double]$dx, [double]$dy, [string]$cloudVariant) {
    $cloudPath = New-CloudPath $cloudVariant
    # center the drawn bounds on the 108 x 108 viewport, otherwise the artwork sits left
    $bounds = $cloudPath.GetBounds()
    $bounds = [System.Drawing.RectangleF]::Union($bounds, $bookPath.GetBounds())
    $shiftX = 54.0 - ($bounds.X + $bounds.Width / 2.0)
    $shiftY = 54.0 - ($bounds.Y + $bounds.Height / 2.0)

    $state = $g.Save()
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $g.TranslateTransform([float]$dx, [float]$dy)
    $g.ScaleTransform([float]$scale, [float]$scale)
    $g.TranslateTransform([float]$shiftX, [float]$shiftY)

    $cloudPen = New-Object System.Drawing.Pen($gold, 2.4)
    $cloudPen.LineJoin = [System.Drawing.Drawing2D.LineJoin]::Round
    $cloudPen.StartCap = [System.Drawing.Drawing2D.LineCap]::Round
    $cloudPen.EndCap = [System.Drawing.Drawing2D.LineCap]::Round
    $g.DrawPath($cloudPen, $cloudPath)
    $cloudPen.Dispose()
    $cloudPath.Dispose()

    $bookPen = New-Object System.Drawing.Pen($ink, 2.7)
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

# legacy icons are fitted from the measured artwork bounds (already centered on 54,54)
$art = Measure-Art $Variant
$artMax = [math]::Max([double]$art.Width, [double]$art.Height)

foreach ($key in $density.Keys) {
    $factor = $density[$key]
    $dir = Join-Path $Res "mipmap-$key"
    New-Item -ItemType Directory -Path $dir -Force | Out-Null

    # legacy icon: paper background, artwork fitted to the square
    $size = [int][math]::Round(48 * $factor)
    $legacy = New-Object System.Drawing.Bitmap($size, $size)
    $g1 = [System.Drawing.Graphics]::FromImage($legacy)
    $g1.Clear($paper)
    $scale1 = $size * 0.82 / $artMax
    $dx1 = $size / 2.0 - 54.0 * $scale1
    $dy1 = $size / 2.0 - 54.0 * $scale1
    Draw-Glyph $g1 $scale1 $dx1 $dy1 $Variant
    $g1.Dispose()
    $legacy.Save((Join-Path $dir "ic_launcher.png"), [System.Drawing.Imaging.ImageFormat]::Png)
    $legacy.Dispose()

    # adaptive foreground: transparent, authored space maps to the full viewport
    $foreSize = [int][math]::Round(108 * $factor)
    $fore = New-Object System.Drawing.Bitmap($foreSize, $foreSize)
    $g2 = [System.Drawing.Graphics]::FromImage($fore)
    $g2.Clear([System.Drawing.Color]::Transparent)
    Draw-Glyph $g2 ($foreSize / 108.0) 0 0 $Variant
    $g2.Dispose()
    $fore.Save((Join-Path $dir "ic_launcher_foreground.png"), [System.Drawing.Imaging.ImageFormat]::Png)
    $fore.Dispose()
}

# 512 px preview of the selected variant
$preview = New-Object System.Drawing.Bitmap(512, 512)
$g3 = [System.Drawing.Graphics]::FromImage($preview)
$g3.Clear($paper)
Draw-Glyph $g3 (512.0 / 108.0) 0 0 $Variant
$g3.Dispose()
$preview.Save((Join-Path $Build "icon-preview.png"), [System.Drawing.Imaging.ImageFormat]::Png)
$preview.Dispose()

# side-by-side sheet for the candidate variants (old A on the left as reference)
$tile = 220
$gap = 16
$names = @("A", "A1", "A2", "A3")
$sheet = New-Object System.Drawing.Bitmap(($tile * $names.Count + $gap * ($names.Count + 1)), ($tile + $gap * 2))
$gs = [System.Drawing.Graphics]::FromImage($sheet)
$gs.Clear([System.Drawing.ColorTranslator]::FromHtml("#ECE7D6"))
$labelFont = New-Object System.Drawing.Font("Segoe UI", 12)
$labelBrush = New-Object System.Drawing.SolidBrush([System.Drawing.ColorTranslator]::FromHtml("#8A8574"))
for ($i = 0; $i -lt $names.Count; $i++) {
    $x = $gap + $i * ($tile + $gap)
    $tileBmp = New-Object System.Drawing.Bitmap($tile, $tile)
    $gt = [System.Drawing.Graphics]::FromImage($tileBmp)
    $gt.Clear($paper)
    Draw-Glyph $gt ($tile / 108.0) 0 0 $names[$i]
    $gt.Dispose()
    $gs.DrawImage($tileBmp, $x, $gap)
    $tileBmp.Dispose()
    $gs.DrawString($names[$i], $labelFont, $labelBrush, [float]($x + 8), [float]($gap + 6))
}
$gs.Dispose()
$sheet.Save((Join-Path $Build "icon-variants.png"), [System.Drawing.Imaging.ImageFormat]::Png)
$sheet.Dispose()
$labelFont.Dispose()
$labelBrush.Dispose()

$bookPath.Dispose()

Write-Host "Variant $Variant written to $Res" -ForegroundColor Green
Write-Host "Preview: $(Join-Path $Build 'icon-preview.png')" -ForegroundColor Green
Write-Host "Variants: $(Join-Path $Build 'icon-variants.png')" -ForegroundColor Green
