param([Parameter(Mandatory)][string]$Source)
$ErrorActionPreference = 'Stop'
$out = Join-Path $PSScriptRoot '../../build/KUDA-ELN-Hall.zip'
if ((Resolve-Path -LiteralPath $Source).Path -eq [IO.Path]::GetFullPath($out)) { throw 'Use the original KUDA zip.' }
$code = Get-Content -LiteralPath "$PSScriptRoot/lines.glsl" -Raw
Copy-Item -LiteralPath $Source -Destination $out -Force
$zip = [IO.Compression.ZipFile]::Open([IO.Path]::GetFullPath($out), 'Update')
try {
    foreach ($entry in $zip.Entries) {
        if ($entry.FullName -notmatch '^shaders/(world-?1/)?(composite\.fsh|gbuffers_(block|entities)\.[vf]sh|shadow\.vsh)$') { continue }
        $reader = [IO.StreamReader]::new($entry.Open())
        try { $src = $reader.ReadToEnd() } finally { $reader.Dispose() }
        if ($entry.Name.EndsWith('.vsh')) {
            # Fixed-function user clip planes must receive eye-space coordinates.
            $src = $src.Replace('void main() {', "void main() {`n    gl_ClipVertex = gl_ModelViewMatrix * gl_Vertex;")
            if ($entry.Name -ne 'shadow.vsh') {
                $src = $src.Replace('void main() {', "out float elnGlass;`nvoid main() {`n    elnGlass = all(equal(gl_MultiTexCoord1.xy, vec2(239.0,238.0))) ? 0.8 : 0.0;")
            }
            if (!$src.Contains('gl_ClipVertex =')) { throw $entry.FullName }
        } elseif ($entry.Name.StartsWith('gbuffers_')) {
            $src = $src.Replace('void main() {', "in float elnGlass;`nvoid main() {")
            $src = $src.Replace('lmcoord.s, 0.0, 1.0);', 'lmcoord.s, elnGlass, 1.0);')
            if (!$src.Contains('lmcoord.s, elnGlass,')) { throw $entry.FullName }
        } else {
            if ($src -notmatch 'uniform vec3 cameraPosition;') {
                $src = $src.Replace('uniform mat4 gbufferModelViewInverse;', "uniform mat4 gbufferModelViewInverse;`nuniform vec3 cameraPosition;")
            }
            $match = [regex]::Match($src, 'vec3 newGaux3TorchLightmap[^;]*;')
            if (!$match.Success -or !$src.Contains('void main() {') -or $src.Contains('elnLineCount')) {
                throw "Unexpected KUDA source in $($entry.FullName)"
            }
            $src = $src.Insert($match.Index + $match.Length, "`n    if (land) newTorchLightmap = elnBlockLight(newTorchLightmap, fragposition1.xyz, torchLightmap);")
            $src = $src.Replace('void main() {', "$code`nvoid main() {")
            $src = $src.Replace('color.rgb = lowlightEye(color.rgb);', 'if (abs(material - 0.8) >= 0.01) color.rgb = lowlightEye(color.rgb);')
            $src = $src.Replace('color.rgb *= newLightmap;', 'color.rgb *= abs(material - 0.8) < 0.01 ? vec3(0.8) : newLightmap;')
        }
        $stream = $entry.Open()
        try {
            $stream.SetLength(0)
            $bytes = [Text.Encoding]::UTF8.GetBytes($src)
            $stream.Write($bytes, 0, $bytes.Length)
        } finally { $stream.Dispose() }
    }
} finally { $zip.Dispose() }
