<#
.SYNOPSIS
  Testa e empacota o Dionisio para Windows em dist\ e apaga todos os resíduos de build.
  dist\ é recriada a cada execução: só existe a build atual.

.EXAMPLE
  .\scripts\build.ps1                 # versão do gradle.properties
  .\scripts\build.ps1 -Version 1.1.0
#>
param([string]$Version, [switch]$SkipTests)
$ErrorActionPreference = 'Stop'
if ($PSVersionTable.PSVersion.Major -lt 7) { throw 'Use o PowerShell 7 (pwsh).' }
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
if (-not $Version) {
    $Version = (Select-String -Path gradle.properties -Pattern '^dionisio\.version=(.+)$').Matches[0].Groups[1].Value.Trim()
}
if ($Version -notmatch '^\d+\.\d+\.\d+$') { throw "Versão inválida: $Version" }
Write-Host "==> Dionisio $Version" -ForegroundColor Cyan
& (Join-Path $PSScriptRoot 'get-codecs.ps1')

if (Test-Path dist) { Remove-Item dist -Recurse -Force }
$residue = '.gradle', '.kotlin', 'build', 'desktop\build', 'desktop\.kotlin'
foreach ($r in $residue) { if (Test-Path $r) { Remove-Item $r -Recurse -Force } }

# O jlink e o jpackage não aceitam acentos no caminho ("Dionísio"): a build roda numa cópia temporária.
$base = [IO.Path]::GetTempPath()
if ($base -match '[^\x20-\x7E]') { $base = "$env:SystemDrive\" }
$work = Join-Path $base "dionisio-build-$PID"
New-Item -ItemType Directory $work | Out-Null

$done = $false
try {
    Get-ChildItem $root -Force | Where-Object Name -NotIn '.git', 'dist' | Copy-Item -Destination $work -Recurse -Force
    Set-Location $work
    $common = "-Pdionisio.version=$Version", '--console=plain', '--no-configuration-cache'
    if (-not $SkipTests) {
        & .\gradlew.bat @common :desktop:test
        if ($LASTEXITCODE -ne 0) { throw 'Os testes falharam; nada foi empacotado.' }
    }
    & .\gradlew.bat @common :desktop:packageExe :desktop:packageMsi :desktop:createDistributable
    if ($LASTEXITCODE -ne 0) { throw 'Falha na build do Gradle.' }

    $out = New-Item -ItemType Directory (Join-Path $root 'dist')
    $bin = 'desktop\build\compose\binaries\main'
    Copy-Item "$bin\exe\Dionisio-$Version.exe" "$out\Dionisio-$Version-windows-setup.exe"
    Copy-Item "$bin\msi\Dionisio-$Version.msi" "$out\Dionisio-$Version-windows.msi"
    # Este arquivo faz o app guardar as preferências na própria pasta e não se atualizar sozinho.
    Set-Content "$bin\app\Dionisio\portatil.txt" 'Versao portatil do Dionisio. Nao apague este arquivo.' -Encoding ascii
    Compress-Archive -Path "$bin\app\Dionisio" -DestinationPath "$out\Dionisio-$Version-windows-portable.zip" -CompressionLevel Optimal

    Get-ChildItem $out -File | ForEach-Object { '{0}  {1}' -f (Get-FileHash $_.FullName -Algorithm SHA256).Hash.ToLower(), $_.Name } |
        Set-Content "$out\SHA256SUMS.txt" -Encoding ascii
    $done = $true
}
finally {
    if (Test-Path gradlew.bat) { & .\gradlew.bat --stop | Out-Null }
    Set-Location $root
    Remove-Item $work -Recurse -Force -ErrorAction Continue
    # Uma build pela metade não pode parecer pronta.
    if (-not $done) { Remove-Item dist -Recurse -Force -ErrorAction SilentlyContinue }
}
Write-Host "`n==> Pacotes em dist\:" -ForegroundColor Green
Get-ChildItem dist | Format-Table Name, @{ n = 'MB'; e = { [math]::Round($_.Length / 1MB, 1) } } -AutoSize
