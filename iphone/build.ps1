param(
    [Parameter(Mandatory)] [string]$Jdk,
    [string]$Runtime,
    [string]$Output,
    [string]$TrackLayouts
)

$ErrorActionPreference = 'Stop'
$Jdk = (Resolve-Path -LiteralPath $Jdk).Path
$root = Split-Path -Parent $PSScriptRoot
if (-not $Output) { $Output = Join-Path $root 'Pitwall-iPhone-Windows.zip' }
if ($Runtime) { $Runtime = (Resolve-Path -LiteralPath $Runtime).Path }
$staging = Join-Path ([IO.Path]::GetTempPath()) ('pitwall-iphone-' + [Guid]::NewGuid().ToString('N'))
$classes = Join-Path $staging 'classes'
$package = Join-Path $staging 'Pitwall-iPhone'
$runtimeTarget = Join-Path $package 'runtime'
$inputSource = Join-Path $root 'app/src/main'
New-Item -ItemType Directory -Path $classes, $package -Force | Out-Null

function Invoke-JavaTool([string]$Path, [string[]]$Arguments) {
    & $Path @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$(Split-Path -Leaf $Path) exited with code $LASTEXITCODE" }
}

try {
    $shared = @('Telemetry', 'Demo', 'RaceTimeline', 'LapTracker', 'LapLog', 'TrackMap',
        'TrackLayout', 'TrackLayoutPack', 'StartMapAlignment', 'MapAlignment', 'LapViewport')
    $sharedSources = $shared | ForEach-Object { Join-Path $inputSource "java/io/pitwall/fmtelemetry/$_.java" }
    $relaySources = (Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'java') -File -Filter '*.java').FullName
    Invoke-JavaTool (Join-Path $Jdk 'bin/javac.exe') (@('--release', '17', '-encoding', 'UTF-8', '-d', $classes) +
        $sharedSources + $relaySources)

    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'web') -Destination (Join-Path $classes 'web') -Recurse
    $assets = Join-Path $classes 'assets'
    New-Item -ItemType Directory -Path $assets, (Join-Path $classes 'META-INF') | Out-Null
    foreach ($name in @('track-maps', 'real-track-widths', 'pitwall-track-layouts.pitmaps')) {
        $asset = Join-Path $inputSource "assets/$name"
        if (Test-Path -LiteralPath $asset) { Copy-Item -LiteralPath $asset -Destination $assets -Recurse }
    }
    if ($TrackLayouts) {
        Copy-Item -LiteralPath (Resolve-Path -LiteralPath $TrackLayouts).Path `
            -Destination (Join-Path $assets 'pitwall-track-layouts.pitmaps') -Force
    }
    foreach ($name in @('fm8_tracks.tsv', 'fm8_cars.tsv', 'fm8_catalog_license.txt')) {
        Copy-Item -LiteralPath (Join-Path $inputSource "res/raw/$name") -Destination $assets
    }
    $photos = Join-Path $classes 'web/car-top'
    Copy-Item -LiteralPath (Join-Path $inputSource 'assets/car-top') -Destination $photos -Recurse
    Copy-Item -LiteralPath (Join-Path $inputSource 'res/drawable-nodpi/su7_ultra_photo.png') -Destination (Join-Path $photos 'default.png')
    Add-Type -AssemblyName System.Drawing
    $icon = [Drawing.Bitmap]::new(180, 180)
    $canvas = [Drawing.Graphics]::FromImage($icon)
    $font = [Drawing.Font]::new('Segoe UI', 91, [Drawing.FontStyle]::Bold, [Drawing.GraphicsUnit]::Pixel)
    $brush = [Drawing.SolidBrush]::new([Drawing.Color]::FromArgb(255, 152, 56))
    try {
        $canvas.Clear([Drawing.Color]::FromArgb(16, 18, 23))
        $canvas.TextRenderingHint = [Drawing.Text.TextRenderingHint]::AntiAliasGridFit
        $canvas.DrawString('P', $font, $brush, [single]52, [single]18)
        $canvas.FillRectangle($brush, 48, 129, 84, 7)
        $icon.Save((Join-Path $classes 'web/icon.png'), [Drawing.Imaging.ImageFormat]::Png)
    } finally {
        $brush.Dispose()
        $font.Dispose()
        $canvas.Dispose()
        $icon.Dispose()
    }
    [IO.File]::WriteAllText((Join-Path $classes 'META-INF/MANIFEST.MF'),
        "Manifest-Version: 1.0`r`nMain-Class: io.pitwall.fmtelemetry.IphoneRelay`r`n`r`n")
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    [IO.Compression.ZipFile]::CreateFromDirectory($classes, (Join-Path $package 'pitwall-iphone.jar'))
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'start.cmd') -Destination (Join-Path $package 'Start-Pitwall.cmd')
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'README.md') -Destination (Join-Path $package 'README.md')
    foreach ($name in @('LICENSE', 'THIRD_PARTY.md')) {
        Copy-Item -LiteralPath (Join-Path $root $name) -Destination $package
    }

    $jlink = Join-Path $Jdk 'bin/jlink.exe'
    if (-not $Runtime -and (Test-Path -LiteralPath $jlink)) {
        Invoke-JavaTool $jlink @('--add-modules', 'java.base,jdk.httpserver', '--strip-debug',
            '--no-man-pages', '--no-header-files', '--compress=2', '--output', $runtimeTarget)
    } else {
        if (-not $Runtime) { $Runtime = $Jdk }
        New-Item -ItemType Directory -Path $runtimeTarget | Out-Null
        foreach ($name in @('bin', 'conf', 'legal', 'lib')) {
            Copy-Item -LiteralPath (Join-Path $Runtime $name) -Destination $runtimeTarget -Recurse
        }
        $release = Join-Path $Runtime 'release'
        if (Test-Path -LiteralPath $release) { Copy-Item -LiteralPath $release -Destination $runtimeTarget }
    }
    Invoke-JavaTool (Join-Path $runtimeTarget 'bin/java.exe') @('--add-modules', 'jdk.httpserver', '-version')
    $zip = Join-Path $staging 'Pitwall-iPhone-Windows.zip'
    [IO.Compression.ZipFile]::CreateFromDirectory($package, $zip, [IO.Compression.CompressionLevel]::Optimal, $true)
    Copy-Item -LiteralPath $zip -Destination $Output -Force
    Write-Output $Output
} finally {
    $resolved = (Resolve-Path -LiteralPath $staging).Path
    $temp = [IO.Path]::GetFullPath([IO.Path]::GetTempPath()).TrimEnd('\') + '\'
    if ($resolved.StartsWith($temp, [StringComparison]::OrdinalIgnoreCase)) {
        Remove-Item -LiteralPath $resolved -Recurse -Force
    }
}
