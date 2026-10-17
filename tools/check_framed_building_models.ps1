param([Parameter(Mandatory = $true)][string]$MinecraftJar)

# Partial faces must show all four frame edges without changing vanilla shape, culling or item transforms.
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$modelRoot = Join-Path $PSScriptRoot '..\src\main\resources\assets\vstorage\models\block'
$archive = [IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $MinecraftJar))
try {
    foreach ($shape in @('slab', 'slab_top', 'stairs', 'inner_stairs', 'outer_stairs')) {
        $entry = $archive.GetEntry("assets/minecraft/models/block/$shape.json")
        if ($null -eq $entry) { throw "Missing native model: $shape" }
        $reader = [IO.StreamReader]::new($entry.Open())
        try { $native = $reader.ReadToEnd() | ConvertFrom-Json } finally { $reader.Dispose() }
        $framed = Get-Content -LiteralPath (Join-Path $modelRoot "vs_framed_$shape.json") -Raw | ConvertFrom-Json
        foreach ($element in $framed.elements) {
            foreach ($face in $element.faces.PSObject.Properties) {
                $uv = $face.Value.uv
                if ($uv.Count -ne 4 -or [Math]::Abs($uv[2] - $uv[0]) -ne 16 -or [Math]::Abs($uv[3] - $uv[1]) -ne 16) {
                    throw "Cropped border on $shape / $($face.Name)"
                }
                if (@($uv | Where-Object { $_ -ne 0 -and $_ -ne 16 }).Count -ne 0) {
                    throw "Frame UV outside sprite edges on $shape / $($face.Name)"
                }
                $face.Value.PSObject.Properties.Remove('uv')
            }
        }
        foreach ($element in $native.elements) {
            foreach ($face in $element.faces.PSObject.Properties) { $face.Value.PSObject.Properties.Remove('uv') }
        }
        if (($native | ConvertTo-Json -Depth 20 -Compress) -cne ($framed | ConvertTo-Json -Depth 20 -Compress)) {
            throw "Framed model changed native geometry, culling, textures or item transforms: $shape"
        }
    }
    'All five framed parents preserve native geometry and expose every border edge'
} finally { $archive.Dispose() }
