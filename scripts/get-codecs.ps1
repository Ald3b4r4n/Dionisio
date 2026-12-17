<#
.SYNOPSIS
  Baixa os codecs nativos embutidos no Dionisio (ImageMagick portátil e libjxl), confere o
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
       Keep = @('cjxl.exe', 'djxl.exe', 'LICENSE.*') }
)
foreach ($p in $packages) {
    $dest = Join-Path $target $p.Dir
    if ((Test-Path $dest) -and -not $Force) { Write-Host "ok: $($p.Dir)"; continue }
    $tmp = Join-Path ([IO.Path]::GetTempPath()) ("dionisio-codecs-" + [Guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory $tmp | Out-Null
    try {
        $archive = Join-Path $tmp $p.Name
        if ($From) { Copy-Item (Join-Path $From $p.Name) $archive }
        else { Write-Host "Baixando $($p.Name)..."; Invoke-WebRequest $p.Url -OutFile $archive -UseBasicParsing }
        if ((Get-FileHash $archive -Algorithm SHA256).Hash -ne $p.Hash) { throw "SHA-256 não confere: $($p.Name)" }
        $x = Join-Path $tmp 'x'
        New-Item -ItemType Directory $x | Out-Null
        if ($archive -like '*.zip') {
            # O zip do libjxl usa Deflate64: só o .NET do PowerShell 7 lê.
            Add-Type -AssemblyName System.IO.Compression.FileSystem
            [IO.Compression.ZipFile]::ExtractToDirectory($archive, $x)
        }
        else {
            & "$env:SystemRoot\System32\tar.exe" -xf $archive -C $x
            if ($LASTEXITCODE -ne 0) { throw "Falha ao extrair $($p.Name)" }
        }
        if (Test-Path $dest) { Remove-Item $dest -Recurse -Force }
        New-Item -ItemType Directory $dest | Out-Null
        foreach ($k in $p.Keep) { Get-ChildItem $x -Recurse -File -Filter $k | Copy-Item -Destination $dest }
        Write-Host "ok: $($p.Dir)"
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
'<?xml version="1.0" encoding="UTF-8"?><delegatemap></delegatemap>' | Set-Content (Join-Path $target 'imagemagick\delegates.xml') -Encoding ascii
