param([string]$Out, [string[]]$Names)
# Склеивает снимки из build\emu в одну картинку: .\tools\emu-sheet.ps1 -Out all -Names home,settings
Add-Type -AssemblyName System.Drawing
$d = Join-Path $PSScriptRoot "..\build\emu"
$w = 432; $h = 960; $cols = [Math]::Min(4, $Names.Count); $rows = [Math]::Ceiling($Names.Count / $cols)
$bmp = New-Object Drawing.Bitmap ($w * $cols), ($h * $rows)
$g = [Drawing.Graphics]::FromImage($bmp)
$g.InterpolationMode = [Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
for ($i = 0; $i -lt $Names.Count; $i++) {
    $img = [Drawing.Image]::FromFile("$d\$($Names[$i]).png")
    $g.DrawImage($img, ($i % $cols) * $w, [Math]::Floor($i / $cols) * $h, $w, $h)
    $img.Dispose()
}
$bmp.Save("$d\$Out.png")
"$d\$Out.png"
