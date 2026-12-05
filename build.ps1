param(
    [Parameter(Mandatory)] [string]$Jdk,
    [Parameter(Mandatory)] [string]$PlatformJar,
    [Parameter(Mandatory)] [string]$BuildTools,
    [string]$TrackLayouts,
    [string]$SigningDirectory,
    [string]$Output,
    [switch]$Verify
)

$ErrorActionPreference = 'Stop'
function Invoke-Checked([string]$Executable, [string[]]$Arguments) {
    & $Executable @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "$(Split-Path -Leaf $Executable) exited with code $LASTEXITCODE"
    }
}

$Jdk = (Resolve-Path -LiteralPath $Jdk).Path
$PlatformJar = (Resolve-Path -LiteralPath $PlatformJar).Path
$BuildTools = (Resolve-Path -LiteralPath $BuildTools).Path
$java = Join-Path $Jdk 'bin\java.exe'
$javac = Join-Path $Jdk 'bin\javac.exe'
$keytool = Join-Path $Jdk 'bin\keytool.exe'
$aapt2 = Join-Path $BuildTools 'aapt2.exe'
$zipalign = Join-Path $BuildTools 'zipalign.exe'
$d8 = Join-Path $BuildTools 'lib\d8.jar'
$apksigner = Join-Path $BuildTools 'lib\apksigner.jar'
$staging = Join-Path ([IO.Path]::GetTempPath()) ('pitwall-build-' + [Guid]::NewGuid().ToString('N'))
$classes = Join-Path $staging 'classes'
$dex = Join-Path $staging 'dex'
$generated = Join-Path $staging 'generated'
$sources = Join-Path $staging 'main'
$signing = if ($SigningDirectory) { $SigningDirectory } else { Join-Path $PSScriptRoot '.signing' }
$keystore = Join-Path $signing 'pitwall.p12'
$passwordFile = Join-Path $signing 'password.txt'
New-Item -ItemType Directory -Path $classes, $dex, $generated -Force | Out-Null
try {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'app\src\main') -Destination $sources -Recurse
    $pack = Join-Path $sources 'assets\pitwall-track-layouts.pitmaps'
    if ($TrackLayouts) {
        Copy-Item -LiteralPath (Resolve-Path -LiteralPath $TrackLayouts).Path -Destination $pack -Force
    }
    $resources = Join-Path $staging 'resources.zip'
    $manifest = Join-Path $sources 'AndroidManifest.xml'
    $unsigned = Join-Path $staging 'unaligned.apk'
    $aligned = Join-Path $staging 'aligned.apk'
    $apk = Join-Path $staging 'signed.apk'
    Invoke-Checked $aapt2 @('compile', '--dir', (Join-Path $sources 'res'), '-o', $resources)
    Invoke-Checked $aapt2 @('link', '-I', $PlatformJar, '--manifest', $manifest,
        '--java', $generated, '-o', $unsigned, $resources)
    $javaFiles = Get-ChildItem -LiteralPath $sources, $generated -Recurse -Filter '*.java'
    Invoke-Checked $javac (@('-encoding', 'UTF-8', '--release', '8', '-cp',
        $PlatformJar, '-d', $classes) + $javaFiles.FullName)

    $includePack = Test-Path -LiteralPath $pack -PathType Leaf
    if ($Verify -or $includePack) {
        $testClasses = Join-Path $staging 'test'
        New-Item -ItemType Directory -Path $testClasses | Out-Null
        Invoke-Checked $javac @('-encoding', 'UTF-8', '--release', '8', '-cp', $classes,
            '-d', $testClasses, (Join-Path $PSScriptRoot 'checks\TelemetryCheck.java'))
        if ($Verify) {
            Invoke-Checked $java @('-cp', "$classes;$testClasses", 'io.pitwall.fmtelemetry.TelemetryCheck',
                (Join-Path $sources 'assets\track-maps'))
        }
        if ($includePack) {
            Invoke-Checked $java @('-cp', "$classes;$testClasses", 'io.pitwall.fmtelemetry.TelemetryCheck',
                '--track-layout-pack', $pack)
        }
    }

    $classFiles = Get-ChildItem -LiteralPath $classes -Recurse -Filter '*.class'
    Invoke-Checked $java (@('-cp', $d8, 'com.android.tools.r8.D8', '--release',
        '--min-api', '26', '--lib', $PlatformJar, '--output', $dex) + $classFiles.FullName)
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [IO.Compression.ZipFile]::Open($unsigned, [IO.Compression.ZipArchiveMode]::Update)
    try {
        foreach ($file in (Get-ChildItem -LiteralPath $dex -Filter '*.dex')) {
            [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $file.FullName, $file.Name) | Out-Null
        }
        $assets = Join-Path $sources 'assets'
        foreach ($name in @('LICENSE', 'THIRD_PARTY.md')) {
            Copy-Item -LiteralPath (Join-Path $PSScriptRoot $name) -Destination $assets
        }
        foreach ($file in (Get-ChildItem -LiteralPath $assets -Recurse -File)) {
            # Android asset paths use forward slashes even when built on Windows.
            $entry = 'assets/' + $file.FullName.Substring($assets.Length + 1).Replace('\','/')
            [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $file.FullName, $entry) | Out-Null
        }
    } finally {
        $zip.Dispose()
    }

    Invoke-Checked $zipalign @('-f', '4', $unsigned, $aligned)
    if (!(Test-Path -LiteralPath $keystore)) {
        New-Item -ItemType Directory -Force -Path $signing | Out-Null
        $randomBytes = [byte[]]::new(32)
        $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
        try { $rng.GetBytes($randomBytes) } finally { $rng.Dispose() }
        [IO.File]::WriteAllText($passwordFile, [Convert]::ToBase64String($randomBytes))
        Invoke-Checked $keytool @('-genkeypair', '-noprompt', '-keystore', $keystore,
            '-storetype', 'PKCS12', '-storepass:file', $passwordFile, '-alias', 'pitwall',
            '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000', '-dname', 'CN=Pitwall Telemetry')
    }
    Invoke-Checked $java @('-jar', $apksigner, 'sign', '--ks', $keystore, '--ks-key-alias', 'pitwall',
        '--ks-pass', "file:$passwordFile", '--out', $apk, $aligned)
    Invoke-Checked $java @('-jar', $apksigner, 'verify', '--verbose', $apk)
    Invoke-Checked $zipalign @('-c', '4', $apk)
    $destination = if ($Output) { $Output } else { Join-Path $PSScriptRoot 'Pitwall-Telemetry.apk' }
    Copy-Item -LiteralPath $apk -Destination $destination -Force
    Write-Output $destination
} finally {
    $absoluteTemp = [IO.Path]::GetFullPath([IO.Path]::GetTempPath()).TrimEnd('\') + '\'
    $absoluteStaging = [IO.Path]::GetFullPath($staging)
    if ($absoluteStaging.StartsWith($absoluteTemp, [StringComparison]::OrdinalIgnoreCase) -and
            (Split-Path -Leaf $absoluteStaging) -match '^pitwall-build-[a-f0-9]{32}$') {
        Remove-Item -LiteralPath $absoluteStaging -Force -Recurse
    }
}
