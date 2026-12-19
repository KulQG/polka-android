#requires -Version 7.0
[CmdletBinding()]
param(
    [Parameter(Mandatory)] [string] $Keystore,
    [Parameter(Mandatory)] [string] $Alias,
    [string] $UnsignedApk,
    [switch] $Offline,
    [switch] $Publish,
    [string] $NotesFile
)

$ErrorActionPreference = 'Stop'
$repository = 'KulQG/polka-android'
$applicationId = 'ru.polkann.app'
$expectedSigner = 'f0f668952b370a43f25d942db783d9adb8387da21de92aba0c6e4fc6570fe601'
$project = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).Path
$keyPath = (Resolve-Path -LiteralPath $Keystore).Path
$sdk = $env:ANDROID_HOME
if (!$sdk) { $sdk = $env:ANDROID_SDK_ROOT }
if (!$sdk) { throw 'Set ANDROID_HOME to the Android SDK path.' }
$tools = Join-Path $sdk 'build-tools/34.0.0'
$apksigner = Join-Path $tools 'apksigner.bat'
$zipalign = Join-Path $tools 'zipalign.exe'
$aapt2 = Join-Path $tools 'aapt2.exe'
foreach ($tool in @($apksigner, $zipalign, $aapt2)) {
    if (!(Test-Path -LiteralPath $tool -PathType Leaf)) { throw "Cannot find SDK tool $tool" }
}

function Invoke-ReleaseCommand {
    param([string] $Executable, [string[]] $Arguments, [string] $Failure)
    & $Executable @Arguments
    if ($LASTEXITCODE -ne 0) { throw $Failure }
}

function Get-ApkVersion {
    param([string] $Path)
    $badging = Invoke-ReleaseCommand $aapt2 @('dump', 'badging', $Path) 'Cannot inspect the APK.'
    $package = $badging | Select-String '^package:' | Select-Object -First 1
    if (!$package -or $package.Line -notmatch "^package: name='$([regex]::Escape($applicationId))' versionCode='([0-9]+)' versionName='([0-9]+\.[0-9]+(?:\.[0-9]+)?)'") {
        throw 'APK package or version is invalid.'
    }
    return @{ code = [int]$Matches[1]; name = $Matches[2] }
}

if ($Publish -and $UnsignedApk) {
    throw 'Publishing builds the APK from the current committed source. Omit -UnsignedApk.'
}
if ($UnsignedApk) { $UnsignedApk = (Resolve-Path -LiteralPath $UnsignedApk).Path }
if ($NotesFile) { $NotesFile = (Resolve-Path -LiteralPath $NotesFile).Path }
Push-Location -LiteralPath $project
try {
    if ($Publish) {
        $gh = (Get-Command gh -CommandType Application).Source
        $changed = Invoke-ReleaseCommand 'git' @('status', '--porcelain') 'Git status failed.'
        if ($changed) { throw 'Commit pending source changes before publishing.' }
        $branch = Invoke-ReleaseCommand 'git' @('branch', '--show-current') 'Cannot read Git branch.'
        if ($branch -ne 'main') { throw 'Publish from main.' }
        $commit = Invoke-ReleaseCommand 'git' @('rev-parse', 'HEAD') 'Git commit not found.'
        $remote = Invoke-ReleaseCommand $gh @('api', "repos/$repository/commits/main", '--jq', '.sha') 'Cannot read the main branch on GitHub.'
        if ($commit -ne $remote) { throw 'Push the reviewed main commit to GitHub before publishing.' }
    }

    if (!$UnsignedApk) {
        $gradleArgs = @('--no-daemon', '--console=plain', ':app:testDebugUnitTest', ':app:assembleRelease')
        if ($Offline) { $gradleArgs += '--offline' }
        Invoke-ReleaseCommand (Join-Path $project 'gradlew.bat') $gradleArgs 'Gradle release build failed.'
        $UnsignedApk = Join-Path $project 'app/build/outputs/apk/release/app-release-unsigned.apk'
    }
    $version = Get-ApkVersion $UnsignedApk
    if ($version.code -le 3) { throw 'versionCode must be greater than the last pre-updater release, 3.' }
    $tag = "v$($version.name)"
    $stage = (New-Item -ItemType Directory -Force -Path (Join-Path $project ".release/$tag")).FullName
    $apk = Join-Path $stage 'Polka-Android.apk'
    $manifestPath = Join-Path $stage 'update.json'
    $unsignedAligned = Join-Path $stage 'aligned-unsigned.tmp'

    $alignArgs = @('-f', '4', $UnsignedApk, $unsignedAligned)
    Invoke-ReleaseCommand $zipalign $alignArgs 'APK alignment failed.'
    try {
        $signArgs = @('sign', '--v4-signing-enabled', 'false', '--ks', $keyPath, '--ks-key-alias', $Alias, '--out', $apk)
        if ($env:POLKA_STORE_PASSWORD) { $signArgs += @('--ks-pass', 'env:POLKA_STORE_PASSWORD') }
        if ($env:POLKA_KEY_PASSWORD) { $signArgs += @('--key-pass', 'env:POLKA_KEY_PASSWORD') }
        Invoke-ReleaseCommand $apksigner ($signArgs + $unsignedAligned) 'APK signing failed.'
        $certs = Invoke-ReleaseCommand $apksigner @('verify', '--print-certs', $apk) 'APK signature verification failed.'
        $certLines = @($certs | Select-String '^Signer #\d+ certificate SHA-256 digest:')
        if ($certLines.Count -ne 1 -or $certLines[0].Line -ne "Signer #1 certificate SHA-256 digest: $expectedSigner") {
            throw 'The signing certificate differs from the original Полка APK.'
        }
        Invoke-ReleaseCommand $zipalign @('-c', '4', $apk) 'Signed APK alignment check failed.'
        $signedVersion = Get-ApkVersion $apk
        if ($signedVersion.code -ne $version.code -or $signedVersion.name -ne $version.name) {
            throw 'Signed APK version mismatch.'
        }
    } finally {
        if (Test-Path -LiteralPath $unsignedAligned) { Remove-Item -LiteralPath $unsignedAligned }
    }

    $assets = [ordered]@{
        versionCode = $version.code
        versionName = $version.name
        sha256 = (Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()
        apkUrl = "https://github.com/$repository/releases/download/$tag/Polka-Android.apk"
    }
    $assets | ConvertTo-Json | Set-Content -LiteralPath $manifestPath -Encoding utf8NoBOM
    Write-Host "Release files: $stage"

    if ($Publish) {
        $releasesJson = Invoke-ReleaseCommand $gh @('api', "repos/$repository/releases", '--paginate', '--slurp',
            '--jq', 'flatten | map(select(.draft == false and .prerelease == false) | .tag_name)') 'Cannot check prior releases.'
        $publishedTags = $releasesJson | ConvertFrom-Json -NoEnumerate
        foreach ($publishedTag in $publishedTags) {
            if ($publishedTag -match '^v([0-9]+\.[0-9]+(?:\.[0-9]+)?)$') {
                if ([version]$version.name -le [version]$Matches[1]) { throw "Increment versionName after $publishedTag." }
                $oldManifestUri = "https://github.com/$repository/releases/download/$publishedTag/update.json"
                $oldManifest = Invoke-RestMethod -Uri $oldManifestUri
                if (!$oldManifest.versionCode -or $version.code -le [int]$oldManifest.versionCode) {
                    throw "Increment versionCode after $publishedTag."
                }
            }
        }
        $flags = @('release', 'create', $tag, $apk, $manifestPath, '--repo', $repository,
            '--target', $commit, '--title', "Полка $($version.name)", '--latest')
        if ($NotesFile) { $flags += @('--notes-file', $NotesFile) } else { $flags += '--generate-notes' }
        Invoke-ReleaseCommand $gh $flags 'GitHub release could not be published.'
    }
} finally {
    Pop-Location
}
