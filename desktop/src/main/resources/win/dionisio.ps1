# Ponte do Dionisio com recursos do Windows que nao existem na JVM.
# Roda no Windows PowerShell 5.1 (WinRT). Saida sempre em UTF-8.
param(
    [Parameter(Mandatory = $true)][ValidateSet('ocr', 'ocrlangs', 'heic', 'scan', 'wallpaper')][string]$Action,
    [string]$In,
    [string]$Out,
    [string]$Value = ''
)
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = New-Object System.Text.UTF8Encoding $false

function Initialize-WinRT {
    Add-Type -AssemblyName System.Runtime.WindowsRuntime
    $null = [Windows.Storage.StorageFile, Windows.Storage, ContentType = WindowsRuntime]
    $null = [Windows.Storage.StorageFolder, Windows.Storage, ContentType = WindowsRuntime]
    $null = [Windows.Graphics.Imaging.BitmapDecoder, Windows.Graphics, ContentType = WindowsRuntime]
    $null = [Windows.Graphics.Imaging.BitmapEncoder, Windows.Graphics, ContentType = WindowsRuntime]
    $null = [Windows.Graphics.Imaging.SoftwareBitmap, Windows.Graphics, ContentType = WindowsRuntime]
    $null = [Windows.Media.Ocr.OcrEngine, Windows.Foundation, ContentType = WindowsRuntime]
    $null = [Windows.Globalization.Language, Windows.Globalization, ContentType = WindowsRuntime]
    $methods = [System.WindowsRuntimeSystemExtensions].GetMethods()
    $script:asTaskOp = ($methods | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]
    $script:asTaskAction = ($methods | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncAction' })[0]
}
function Wait-Op($op, [Type]$type) {
    $t = $script:asTaskOp.MakeGenericMethod($type).Invoke($null, @($op))
    $null = $t.Wait(-1)
    $t.Result
}
function Wait-Action($action) {
    $null = $script:asTaskAction.Invoke($null, @($action)).Wait(-1)
}
function Open-Bitmap([string]$path) {
    $file = Wait-Op ([Windows.Storage.StorageFile]::GetFileFromPathAsync($path)) ([Windows.Storage.StorageFile])
    $stream = Wait-Op ($file.OpenAsync([Windows.Storage.FileAccessMode]::Read)) ([Windows.Storage.Streams.IRandomAccessStream])
    $decoder = Wait-Op ([Windows.Graphics.Imaging.BitmapDecoder]::CreateAsync($stream)) ([Windows.Graphics.Imaging.BitmapDecoder])
    $bitmap = Wait-Op ($decoder.GetSoftwareBitmapAsync([Windows.Graphics.Imaging.BitmapPixelFormat]::Bgra8, [Windows.Graphics.Imaging.BitmapAlphaMode]::Premultiplied)) ([Windows.Graphics.Imaging.SoftwareBitmap])
    $stream.Dispose()
    $bitmap
}

switch ($Action) {
    'ocrlangs' {
        Initialize-WinRT
        [Windows.Media.Ocr.OcrEngine]::AvailableRecognizerLanguages | ForEach-Object { "$($_.LanguageTag)`t$($_.DisplayName)" }
    }
    'ocr' {
        # Uma linha por palavra: linha <TAB> x <TAB> y <TAB> largura <TAB> altura <TAB> texto
        Initialize-WinRT
        $engine = $null
        if ($Value) { $engine = [Windows.Media.Ocr.OcrEngine]::TryCreateFromLanguage((New-Object Windows.Globalization.Language $Value)) }
        if (-not $engine) { $engine = [Windows.Media.Ocr.OcrEngine]::TryCreateFromUserProfileLanguages() }
        if (-not $engine) { throw 'Nenhum idioma de OCR instalado no Windows.' }
        "max`t$([Windows.Media.Ocr.OcrEngine]::MaxImageDimension)"
        $result = Wait-Op ($engine.RecognizeAsync((Open-Bitmap $In))) ([Windows.Media.Ocr.OcrResult])
        $inv = [System.Globalization.CultureInfo]::InvariantCulture
        $n = 0
        foreach ($line in $result.Lines) {
            foreach ($w in $line.Words) {
                $r = $w.BoundingRect
                [string]::Format($inv, "{0}`t{1:0.##}`t{2:0.##}`t{3:0.##}`t{4:0.##}`t{5}", $n, $r.X, $r.Y, $r.Width, $r.Height, $w.Text)
            }
            $n++
        }
    }
    'heic' {
        Initialize-WinRT
        $bitmap = Open-Bitmap $In
        $dir = Split-Path -Parent $Out
        $folder = Wait-Op ([Windows.Storage.StorageFolder]::GetFolderFromPathAsync($dir)) ([Windows.Storage.StorageFolder])
        $file = Wait-Op ($folder.CreateFileAsync((Split-Path -Leaf $Out), [Windows.Storage.CreationCollisionOption]::ReplaceExisting)) ([Windows.Storage.StorageFile])
        $stream = Wait-Op ($file.OpenAsync([Windows.Storage.FileAccessMode]::ReadWrite)) ([Windows.Storage.Streams.IRandomAccessStream])
        $null = [Windows.Graphics.Imaging.BitmapPropertySet, Windows.Graphics, ContentType = WindowsRuntime]
        $props = New-Object Windows.Graphics.Imaging.BitmapPropertySet
        $q = [single]([double]$Value / 100)
        $typed = New-Object Windows.Graphics.Imaging.BitmapTypedValue $q, ([Windows.Foundation.PropertyType]::Single)
        # O PowerShell nao enxerga o Add da projecao WinRT: chama pela interface.
        $null = [System.Collections.Generic.IDictionary[string, Windows.Graphics.Imaging.BitmapTypedValue]].GetMethod('Add').Invoke($props, [object[]]@('ImageQuality', $typed.PSObject.BaseObject))
        $encoder = Wait-Op ([Windows.Graphics.Imaging.BitmapEncoder]::CreateAsync([Windows.Graphics.Imaging.BitmapEncoder]::HeifEncoderId, $stream, $props)) ([Windows.Graphics.Imaging.BitmapEncoder])
        $encoder.SetSoftwareBitmap($bitmap)
        Wait-Action ($encoder.FlushAsync())
        $stream.Dispose()
        'ok'
    }
    'scan' {
        $dialog = New-Object -ComObject WIA.CommonDialog
        $image = $dialog.ShowAcquireImage(0, 0, 65536, '{B96B3CAF-0728-11D3-9D7B-0000F81EF32E}', $false, $true, $false)
        if ($image) { $image.SaveFile($Out); 'ok' } else { 'cancelado' }
    }
    'wallpaper' {
        Add-Type -Namespace Dionisio -Name Desktop -MemberDefinition '[DllImport("user32.dll", CharSet = CharSet.Unicode, SetLastError = true)] public static extern bool SystemParametersInfo(int action, int param, string value, int flags);'
        # Estilo: 0 lado a lado/centralizar, 6 ajustar, 10 preencher
        $key = 'HKCU:\Control Panel\Desktop'
        Set-ItemProperty $key WallpaperStyle $(if ($Value -eq 'fit') { '6' } elseif ($Value -eq 'fill') { '10' } else { '0' })
        Set-ItemProperty $key TileWallpaper $(if ($Value -eq 'tile') { '1' } else { '0' })
        if (-not [Dionisio.Desktop]::SystemParametersInfo(20, 0, $In, 3)) { throw 'O Windows recusou o papel de parede.' }
        'ok'
    }
}
