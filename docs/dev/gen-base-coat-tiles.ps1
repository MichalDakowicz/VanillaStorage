# Derives the four extra base-coat tiles of OVERVIEW §8.6 from block/base.png.
#
# §8.6 draws the shared base coat as five pictures rather than one, so a frame continues across a join. Only one
# of the five is authored: `block/base.png`, the block standing on its own with all four edges framed. The other
# four are this script's output, and they are output rather than art for the same reason the role overlays in
# docs/TEXTURES.md are derived — the base coat is still the placeholder inherited from `storage_trim.png`, and
# four hand-drawn variants of a placeholder is four things to redraw twice.
#
#   base.png            all four edges framed   (authored; ISOLATED)
#   base/row.png        top and bottom framed   (a horizontal run)
#   base/column.png     left and right framed   (a vertical run)
#   base/interior.png   nothing framed          (buried in a wall)
#   base/corner.png     corner pixels only      (an inside corner, the frame turning round a notch)
#
# **This works only while the base coat is a flat fill inside a uniform inset band**, which is exactly what the
# placeholder is. The moment somebody draws a real base coat — a brushed field with a bevelled frame, per §8.5 —
# the mechanical rule stops being able to say which pixels are "frame", and all five tiles have to be drawn as a
# set by hand. Delete this script then; do not try to teach it about bevels.
#
# Run from the repo root:  powershell -ExecutionPolicy Bypass -File docs/dev/gen-base-coat-tiles.ps1

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

$blockDir = Join-Path $PSScriptRoot '..\..\src\main\resources\assets\vstorage\textures\block'
$blockDir = (Resolve-Path $blockDir).Path
$source = Join-Path $blockDir 'base.png'
$outDir = Join-Path $blockDir 'base'

if (-not (Test-Path $source)) { throw "no base.png at $source" }
if (-not (Test-Path $outDir)) { New-Item -ItemType Directory -Path $outDir | Out-Null }

$base = New-Object System.Drawing.Bitmap($source)
if ($base.Width -ne 16 -or $base.Height -ne 16) { throw "base.png is $($base.Width)x$($base.Height); expected 16x16" }

# The fill is whatever is in the middle. The frame is the inset band of rings that differ from it, measured
# along the diagonal so a single pass finds the thickness on all four edges at once.
$fill = $base.GetPixel(8, 8)
$thickness = 0
while ($thickness -lt 8) {
    $c = $base.GetPixel($thickness, $thickness)
    if ($c.ToArgb() -eq $fill.ToArgb()) { break }
    $thickness++
}
if ($thickness -eq 0) { throw "base.png has no frame band: pixel (0,0) already matches the fill" }
if ($thickness -ge 8) { throw "base.png is frame all the way to the middle; the derivation rule does not apply" }
"base.png: fill #{0:X2}{1:X2}{2:X2}{3:X2}, frame band {4}px" -f $fill.A, $fill.R, $fill.G, $fill.B, $thickness

# Each tile says which of the four edges keep their band. The corner tile keeps none of them and then puts the
# corner squares back, because an inside corner is the frame closing an L around a notch and nothing more.
$tiles = @(
    @{ name = 'row';      top = $true;  bottom = $true;  left = $false; right = $false; corners = $false },
    @{ name = 'column';   top = $false; bottom = $false; left = $true;  right = $true;  corners = $false },
    @{ name = 'interior'; top = $false; bottom = $false; left = $false; right = $false; corners = $false },
    @{ name = 'corner';   top = $false; bottom = $false; left = $false; right = $false; corners = $true }
)

foreach ($tile in $tiles) {
    $out = New-Object System.Drawing.Bitmap(16, 16, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    for ($y = 0; $y -lt 16; $y++) {
        for ($x = 0; $x -lt 16; $x++) {
            $inTop = $y -lt $thickness
            $inBottom = $y -ge (16 - $thickness)
            $inLeft = $x -lt $thickness
            $inRight = $x -ge (16 - $thickness)

            $keep = ($inTop -and $tile.top) -or ($inBottom -and $tile.bottom) `
                -or ($inLeft -and $tile.left) -or ($inRight -and $tile.right)

            if (-not $keep -and $tile.corners) {
                # A corner square is where a vertical band and a horizontal band overlap.
                $keep = ($inTop -or $inBottom) -and ($inLeft -or $inRight)
            }

            if ($keep) { $out.SetPixel($x, $y, $base.GetPixel($x, $y)) } else { $out.SetPixel($x, $y, $fill) }
        }
    }
    $path = Join-Path $outDir "$($tile.name).png"
    $out.Save($path, [System.Drawing.Imaging.ImageFormat]::Png)
    $out.Dispose()
    "wrote $path"
}

$base.Dispose()
