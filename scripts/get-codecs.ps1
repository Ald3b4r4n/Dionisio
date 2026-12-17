<#
.SYNOPSIS
  Baixa os codecs (ImageMagick portátil e libjxl) e a IA de recorte embutidos no Dionisio, confere o
  SHA-256 fixado aqui e coloca só o necessário em codecs\windows. Não faz nada se já estiverem lá.
#>
param([switch]$Force, [string]$From = '')
$ErrorActionPreference = 'Stop'
if ($PSVersionTable.PSVersion.Major -lt 7) { throw 'Use o PowerShell 7 (pwsh).' }
$root = Split-Path -Parent $PSScriptRoot
$target = Join-Path $root 'codecs\windows'
$packages = @(
    @{ Name = 'ImageMagick-7.1.2-38-portable-Q16-HDRI-x64.7z'
       Url  = 'https://github.com/ImageMagick/ImageMagick/releases/download/7.1.2-38/ImageMagick-7.1.2-38-portable-Q16-HDRI-x64.7z'
       Hash = '709ceb8d7284812a6f0cf9ab233467271a8e5ed8915cb5383afe91e4fd1da320'
       Dir  = 'imagemagick'
       Keep = @('magick.exe', 'colors.xml', 'english.xml', 'locale.xml', 'LICENSE.txt', 'NOTICE.txt') },
    @{ Name = 'jxl-x64-windows-static.zip'
       Url  = 'https://github.com/libjxl/libjxl/releases/download/v0.13.0/jxl-x64-windows-static.zip'
       Hash = 'e394519c05ea9e5b83947f89b40afbf1ea7c631a608406c5de945a4c5bdcdcb7'
       Dir  = 'libjxl'
       Keep = @('cjxl.exe', 'djxl.exe', 'LICENSE.*') },
    # Motor de IA: só a biblioteca do Windows. A versão acompanha gradle\libs.versions.toml.
    @{ Name = 'onnxruntime-1.32.0.jar'
       Url  = 'https://repo1.maven.org/maven2/com/microsoft/onnxruntime/onnxruntime/1.32.0/onnxruntime-1.32.0.jar'
       Hash = '5f14563a52ac9dd5166c18b18ce837fd7589d4834e76e4e552c7b053d4b0538c'
       Dir  = 'ia'
       Keep = @('onnxruntime.dll', 'onnxruntime4j_jni.dll', 'ThirdPartyNotices.txt') },
    # Modelo que reconhece pessoas e objetos (IS-Net, Apache 2.0); é gravado pela metade do tamanho.
    @{ Name = 'isnet-general-use.onnx'
       Url  = 'https://github.com/danielgatis/rembg/releases/download/v0.0.0/isnet-general-use.onnx'
       Hash = '60920e99c45464f2ba57bee2ad08c919a52bbf852739e96947fbb4358c0d964a'
       Dir  = 'ia'
       File = 'recorte.onnx' }
)
foreach ($p in $packages) {
    $dest = Join-Path $target $p.Dir
    # Pasta dividida por dois pacotes: confere um arquivo de cada um.
    $mark = Join-Path $dest $(if ($p.File) { $p.File } else { $p.Keep[0] })
    if ((Test-Path $mark) -and -not $Force) { Write-Host "ok: $($p.Name)"; continue }
    $tmp = Join-Path ([IO.Path]::GetTempPath()) ("dionisio-codecs-" + [Guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory $tmp | Out-Null
    try {
        $archive = Join-Path $tmp $p.Name
        if ($From) { Copy-Item (Join-Path $From $p.Name) $archive }
        else { Write-Host "Baixando $($p.Name)..."; Invoke-WebRequest $p.Url -OutFile $archive -UseBasicParsing }
        if ((Get-FileHash $archive -Algorithm SHA256).Hash -ne $p.Hash) { throw "SHA-256 não confere: $($p.Name)" }
        if ($p.File) {
            New-Item -ItemType Directory $dest -Force | Out-Null
            & (Join-Path $PSScriptRoot 'shrink-model.ps1') -In $archive -Out $mark
            Write-Host "ok: $($p.Name)"
            continue
        }
        $x = Join-Path $tmp 'x'
        New-Item -ItemType Directory $x | Out-Null
        if ($archive -match '\.(zip|jar)$') {
            # O zip do libjxl usa Deflate64: só o .NET do PowerShell 7 lê.
            Add-Type -AssemblyName System.IO.Compression.FileSystem
            [IO.Compression.ZipFile]::ExtractToDirectory($archive, $x)
        }
        else {
            & "$env:SystemRoot\System32\tar.exe" -xf $archive -C $x
            if ($LASTEXITCODE -ne 0) { throw "Falha ao extrair $($p.Name)" }
        }
        # Só a pasta da IA é dividida; nas outras, restos da versão anterior saem.
        if ((Test-Path $dest) -and $p.Dir -ne 'ia') { Remove-Item $dest -Recurse -Force }
        New-Item -ItemType Directory $dest -Force | Out-Null
        foreach ($k in $p.Keep) { Get-ChildItem $x -Recurse -File -Filter $k | Copy-Item -Destination $dest }
        Write-Host "ok: $($p.Name)"
    }
    finally { Remove-Item $tmp -Recurse -Force -ErrorAction SilentlyContinue }
}
# Política própria: sem rede, sem delegates e sem formatos de script, porque o app abre arquivos de terceiros.
@'
<?xml version="1.0" encoding="UTF-8"?>
<policymap>
  <policy domain="delegate" rights="none" pattern="*"/>
  <policy domain="filter" rights="none" pattern="*"/>
  <policy domain="path" rights="none" pattern="@*"/>
  <policy domain="coder" rights="none" pattern="{URL,HTTP,HTTPS,FTP,MSL,MVG,MSVG,EPHEMERAL,SHOW,WIN,PLT,PS,PS2,PS3,EPS,EPSF,EPSI,EPT,XPS,PDF,PDFA,VIDEO,MPEG,LABEL,CAPTION,TEXT,TXT}"/>
  <policy domain="resource" name="width" value="64KP"/>
  <policy domain="resource" name="height" value="64KP"/>
  <policy domain="resource" name="list-length" value="256"/>
  <policy domain="resource" name="time" value="300"/>
</policymap>
'@ | Set-Content (Join-Path $target 'imagemagick\policy.xml') -Encoding ascii
@'
ONNX Runtime (onnxruntime.dll, onnxruntime4j_jni.dll)
Copyright (c) Microsoft Corporation. MIT License.

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and
associated documentation files (the "Software"), to deal in the Software without restriction,
including without limitation the rights to use, copy, modify, merge, publish, distribute,
sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or
substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT
NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM,
DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.

Model recorte.onnx
IS-Net "general use", from "Highly Accurate Dichotomous Image Segmentation" (Qin et al., ECCV 2022),
https://github.com/xuebinqin/DIS, Apache License 2.0 (http://www.apache.org/licenses/LICENSE-2.0),
as converted to ONNX by the rembg project (https://github.com/danielgatis/rembg).
Modified for Dionisio: weights stored in 16 bits.
'@ | Set-Content (Join-Path $target 'ia\LICENSES.txt') -Encoding utf8
'<?xml version="1.0" encoding="UTF-8"?><delegatemap></delegatemap>' | Set-Content (Join-Path $target 'imagemagick\delegates.xml') -Encoding ascii
