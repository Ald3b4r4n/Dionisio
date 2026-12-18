<#
.SYNOPSIS
  Publica os pacotes de dist\ como release no GitHub (requer gh autenticado) e apaga as
  releases anteriores, para ficar só a atual. As tags do git continuam, então o código de
  cada versão nunca se perde. Use -KeepOld para manter as releases antigas.

  Rode .\scripts\build.ps1 antes. O app procura atualizações nesta release: no Windows baixa o
  -windows-setup.exe, no Android o -android.apk, e confere o SHA256SUMS.txt.
#>
param([string]$Version, [string]$NotesFile, [switch]$KeepOld)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
if (-not $Version) {
    $Version = (Select-String -Path gradle.properties -Pattern '^dionisio\.version=(.+)$').Matches[0].Groups[1].Value.Trim()
}
$tag = "v$Version"
$expected = "Dionisio-$Version-windows-setup.exe", "Dionisio-$Version-windows.msi", "Dionisio-$Version-windows-portable.zip", "Dionisio-$Version-android.apk", 'SHA256SUMS.txt'
foreach ($f in $expected) { if (-not (Test-Path "dist\$f")) { throw "Falta dist\$f. Rode .\scripts\build.ps1 antes." } }
foreach ($line in Get-Content dist\SHA256SUMS.txt) {
    $hash, $name = $line -split '  ', 2
    if ((Get-FileHash "dist\$name" -Algorithm SHA256).Hash -ne $hash) { throw "SHA-256 não confere: $name" }
}
$notes = if ($NotesFile) { '--notes-file', $NotesFile } else { '--notes', "Dionisio $Version para Windows 10 e 11 (64 bits) e Android 10 ou mais novo." }
gh release create $tag ($expected | ForEach-Object { "dist\$_" }) --title "Dionisio $Version" @notes --latest
if ($LASTEXITCODE -ne 0) { throw 'Falha ao criar a release.' }

# Só depois de a nova estar no ar.
if (-not $KeepOld) {
    $old = gh release list --limit 100 --json tagName --jq '.[].tagName' | Where-Object { $_ -and $_ -ne $tag }
    foreach ($t in $old) {
        gh release delete $t --yes
        if ($LASTEXITCODE -eq 0) { Write-Host "Release anterior apagada: $t" }
    }
}
