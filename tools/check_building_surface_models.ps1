param([Parameter(Mandatory = $true)][string]$MinecraftJar)

# Check actual generated item/fallback geometry: native volume's exposed surface exactly once, 1:1 UVs.
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$modelRoot = Join-Path $PSScriptRoot '..\src\generated\client\assets\vstorage\models\block'
$models = [ordered]@{ slab = 'slab'; slab_top = 'slab_top'; stairs = 'stairs'; stairs_inner = 'inner_stairs'; stairs_outer = 'outer_stairs' }
$directions = [ordered]@{ down = @(1, -1, 0, 2); up = @(1, 1, 0, 2); north = @(2, -1, 0, 1); south = @(2, 1, 0, 1); west = @(0, -1, 2, 1); east = @(0, 1, 2, 1) }
function Test-ShapeSolid($Boxes, [double[]]$Point) {
    foreach ($box in $Boxes) {
        if ($Point[0] -ge $box.from[0] -and $Point[0] -lt $box.to[0] -and
            $Point[1] -ge $box.from[1] -and $Point[1] -lt $box.to[1] -and
            $Point[2] -ge $box.from[2] -and $Point[2] -lt $box.to[2]) { return $true }
    }
    return $false
}
$archive = [IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $MinecraftJar))
try {
    foreach ($mapping in $models.GetEnumerator()) {
        $reader = [IO.StreamReader]::new($archive.GetEntry("assets/minecraft/models/block/$($mapping.Value).json").Open())
        try { $native = $reader.ReadToEnd() | ConvertFrom-Json } finally { $reader.Dispose() }
        $model = Get-Content -LiteralPath (Join-Path $modelRoot "base_coat_$($mapping.Key).json") -Raw | ConvertFrom-Json
        if ($model.parent -ne "minecraft:block/$($mapping.Value)") { throw "Changed native item-transform parent: $($mapping.Key)" }
        $actual = [Collections.Generic.HashSet[string]]::new()
        foreach ($element in $model.elements) {
            if ($element.faces.PSObject.Properties.Count -gt 1) { throw 'Unexpected multi-face element in surface model' }
            foreach ($face in $element.faces.PSObject.Properties) {
                $axes = $directions[$face.Name]
                $depth = $element.from[$axes[0]]
                $du = $element.to[$axes[2]] - $element.from[$axes[2]]
                $dv = $element.to[$axes[3]] - $element.from[$axes[3]]
                $uv = $face.Value.uv
                if ($depth -ne $element.to[$axes[0]] -or $du -le 0 -or $dv -le 0) { throw 'Degenerate or volumetric surface patch' }
                if ($uv[2] - $uv[0] -ne $du -or $uv[3] - $uv[1] -ne $dv) { throw "Stretched texels: $($mapping.Key)" }
                if (@($uv | Where-Object { $_ -lt 0 -or $_ -gt 16 }).Count -gt 0) { throw 'UV outside sprite' }
                if (($depth -eq 0 -or $depth -eq 16) -and $face.Value.cullface -ne $face.Name) { throw 'Missing boundary cullface' }
                if ($depth -eq 8 -and $null -ne $face.Value.cullface) { throw 'Internal step face incorrectly culled' }
                for ($v = $element.from[$axes[3]]; $v -lt $element.to[$axes[3]]; $v++) {
                    for ($u = $element.from[$axes[2]]; $u -lt $element.to[$axes[2]]; $u++) {
                        if (-not $actual.Add("$($face.Name):${depth}:${u}:${v}")) { throw 'Overlapping surface patches' }
                    }
                }
            }
        }
        $expected = [Collections.Generic.HashSet[string]]::new()
        foreach ($face in $directions.GetEnumerator()) {
            $axes = $face.Value
            foreach ($depth in @(0, 8, 16)) {
                for ($v = 0; $v -lt 16; $v++) { for ($u = 0; $u -lt 16; $u++) {
                    [double[]]$point = @(0, 0, 0)
                    $point[$axes[0]] = $depth - $axes[1] * 0.5
                    $point[$axes[2]] = $u + 0.5
                    $point[$axes[3]] = $v + 0.5
                    $inside = Test-ShapeSolid $native.elements $point
                    $point[$axes[0]] += $axes[1]
                    if ($inside -and -not (Test-ShapeSolid $native.elements $point)) {
                        $null = $expected.Add("$($face.Key):${depth}:${u}:${v}")
                    }
                } }
            }
        }
        if (-not $actual.SetEquals($expected)) { throw "Generated mesh differs from native exposed volume: $($mapping.Key)" }
    }
    'All five generated surface models preserve native exposed geometry, culling, transforms and 1:1 texel scale'
} finally { $archive.Dispose() }
