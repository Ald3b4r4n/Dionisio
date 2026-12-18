<#
.SYNOPSIS
  Testa e empacota o Dionisio para Windows e Android em dist\ e apaga todos os resíduos de build.
  dist\ é recriada a cada execução: só existe a build atual.

  Tudo o que a build cria (cópia de trabalho, arquivos temporários e cache do Gradle) fica no
  mesmo disco do projeto e é apagado no fim. Nada vai para o disco C.

  O Android precisa do SDK (ANDROID_HOME ou local.properties) e da assinatura em
  keystore.properties, na raiz (fora do Git). -SkipAndroid gera só o Windows.

.EXAMPLE
  .\scripts\build.ps1                 # versão do gradle.properties
  .\scripts\build.ps1 -Version 1.3.0
  .\scripts\build.ps1 -KeepCache      # guarda o cache do Gradle para a próxima build
#>
param([string]$Version, [switch]$SkipTests, [switch]$SkipAndroid, [switch]$KeepCache)
$ErrorActionPreference = 'Stop'
if ($PSVersionTable.PSVersion.Major -lt 7) { throw 'Use o PowerShell 7 (pwsh).' }
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
if (-not $Version) {
    $Version = (Select-String -Path gradle.properties -Pattern '^dionisio\.version=(.+)$').Matches[0].Groups[1].Value.Trim()
}
if ($Version -notmatch '^\d+\.\d+\.\d+$') { throw "Versão inválida: $Version" }
if (-not $SkipAndroid) {
    if (-not (Test-Path keystore.properties)) { throw 'Falta keystore.properties (assinatura do APK). Use -SkipAndroid para gerar só o Windows.' }
    if (-not $env:ANDROID_HOME -and -not (Select-String -Path local.properties -Pattern '^sdk\.dir=' -Quiet -ErrorAction SilentlyContinue)) {
        throw 'Defina ANDROID_HOME com a pasta do SDK do Android, ou use -SkipAndroid.'
    }
}
Write-Host "==> Dionisio $Version" -ForegroundColor Cyan
& (Join-Path $PSScriptRoot 'get-codecs.ps1')

if (Test-Path dist) { Remove-Item dist -Recurse -Force }
$residue = '.gradle', '.kotlin', 'build', 'desktop\build', 'desktop\.kotlin', 'android\build', 'android\.kotlin', 'android\.cxx', 'shared\build'
foreach ($r in $residue) { if (Test-Path $r) { Remove-Item $r -Recurse -Force } }

# O jlink e o jpackage não aceitam acentos no caminho ("Dionísio"): a build roda numa cópia
# na raiz do mesmo disco do projeto, com a pasta temporária e o cache do Gradle lá dentro.
$drive = Split-Path -Qualifier $root
$work = Join-Path "$drive\" "dionisio-build-$PID"
$gradleHome = if ($env:DIONISIO_GRADLE_HOME) { $env:DIONISIO_GRADLE_HOME } else { Join-Path "$drive\" 'dionisio-gradle' }
New-Item -ItemType Directory $work, "$work\.tmp" | Out-Null
$saved = @{ TEMP = $env:TEMP; TMP = $env:TMP; GRADLE_USER_HOME = $env:GRADLE_USER_HOME }
$env:TEMP = $env:TMP = "$work\.tmp"
$env:GRADLE_USER_HOME = $gradleHome

$done = $false
try {
    Get-ChildItem $root -Force | Where-Object Name -NotIn '.git', 'dist', '.tmp' | Copy-Item -Destination $work -Recurse -Force
    Set-Location $work
    $common = "-Pdionisio.version=$Version", '--console=plain', '--no-configuration-cache', '-Pkotlin.compiler.execution.strategy=in-process', "-Djava.io.tmpdir=$work\.tmp"
    if (-not $SkipTests) {
        & .\gradlew.bat @common :desktop:test
        if ($LASTEXITCODE -ne 0) { throw 'Os testes falharam; nada foi empacotado.' }
    }
    $tasks = ':desktop:packageExe', ':desktop:packageMsi', ':desktop:createDistributable'
    if (-not $SkipAndroid) { $tasks += ':android:assembleRelease' }
    & .\gradlew.bat @common @tasks
    if ($LASTEXITCODE -ne 0) { throw 'Falha na build do Gradle.' }

    $out = New-Item -ItemType Directory (Join-Path $root 'dist')
    $bin = 'desktop\build\compose\binaries\main'
    Copy-Item "$bin\exe\Dionisio-$Version.exe" "$out\Dionisio-$Version-windows-setup.exe"
    Copy-Item "$bin\msi\Dionisio-$Version.msi" "$out\Dionisio-$Version-windows.msi"
    # Este arquivo faz o app guardar as preferências na própria pasta e não se atualizar sozinho.
    Set-Content "$bin\app\Dionisio\portatil.txt" 'Versao portatil do Dionisio. Nao apague este arquivo.' -Encoding ascii
    Compress-Archive -Path "$bin\app\Dionisio" -DestinationPath "$out\Dionisio-$Version-windows-portable.zip" -CompressionLevel Optimal
    if (-not $SkipAndroid) {
        Copy-Item "android\build\outputs\apk\release\Dionisio-$Version-release.apk" "$out\Dionisio-$Version-android.apk"
    }

    Get-ChildItem $out -File | ForEach-Object { '{0}  {1}' -f (Get-FileHash $_.FullName -Algorithm SHA256).Hash.ToLower(), $_.Name } |
        Set-Content "$out\SHA256SUMS.txt" -Encoding ascii
    $done = $true
}
finally {
    if (Test-Path gradlew.bat) { & .\gradlew.bat --stop | Out-Null }
    Set-Location $root
    foreach ($k in $saved.Keys) { Set-Item "env:$k" $saved[$k] }
    Remove-Item $work -Recurse -Force -ErrorAction Continue
    if (-not $KeepCache -and -not $env:DIONISIO_GRADLE_HOME) { Remove-Item $gradleHome -Recurse -Force -ErrorAction Continue }
    # Uma build pela metade não pode parecer pronta.
    if (-not $done) { Remove-Item dist -Recurse -Force -ErrorAction SilentlyContinue }
}
Write-Host "`n==> Pacotes em dist\:" -ForegroundColor Green
Get-ChildItem dist | Format-Table Name, @{ n = 'MB'; e = { [math]::Round($_.Length / 1MB, 1) } } -AutoSize
