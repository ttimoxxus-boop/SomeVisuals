param(
    [switch]$SkipBuild,
    [switch]$SkipModBuild,
    [switch]$SkipRelease
)

# Builds the mod and launcher, signs the updater artifact, and publishes a
# GitHub Release containing the installer, latest.json manifest and checksums.
# Usage: powershell -ExecutionPolicy Bypass -File scripts\release.ps1

$ErrorActionPreference = 'Continue'
try { [Console]::OutputEncoding = [System.Text.Encoding]::UTF8 } catch {}

$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

$gh = Join-Path $env:ProgramFiles 'GitHub CLI\gh.exe'
if (-not (Test-Path $gh)) { $gh = 'gh' }

$conf = Get-Content 'launcher/src-tauri/tauri.conf.json' -Raw -Encoding UTF8 | ConvertFrom-Json
$version = [string]$conf.version
$tag = "v$version"
$repo = ((git remote get-url origin) -replace '^https://github\.com/', '' -replace '\.git$', '').Trim()
if (-not $repo) { throw 'Cannot detect GitHub repository from git remote origin' }

$utf8 = New-Object System.Text.UTF8Encoding($false)
function Write-Utf8([string]$Path, [string]$Text) {
    [System.IO.File]::WriteAllText((Join-Path $root $Path), $Text, $utf8)
}

Write-Host "Releasing Some Visuals Launcher $version ($repo)"

if (-not $SkipBuild) {
    if (-not $SkipModBuild) {
        Write-Host 'Building mod...'
        & .\gradlew.bat build 2>&1 | Select-Object -Last 6
        if ($LASTEXITCODE -ne 0) { throw 'Mod build failed' }
    }

    $jar = 'build/libs/some-visuals-1.21.11.jar'
    if (-not (Test-Path $jar)) { throw "Missing mod jar: $jar" }

    # Make sure MSVC / Windows SDK tools are on PATH for the Rust release build.
    if (-not (Get-Command cl.exe -ErrorAction SilentlyContinue)) {
        $base = "${env:ProgramFiles(x86)}\Microsoft Visual Studio\2022\BuildTools"
        if (Test-Path $base) {
            $msvc = Get-ChildItem "$base\VC\Tools\MSVC" -Directory | Select-Object -Last 1
            $kit = "${env:ProgramFiles(x86)}\Windows Kits\10"
            $sdk = Get-ChildItem "$kit\Lib" -Directory | Where-Object { $_.Name -match '^10\.' } | Select-Object -Last 1
            if ($msvc -and $sdk) {
                $sdkVer = $sdk.Name
                $env:Path = "$env:USERPROFILE\.cargo\bin;$($msvc.FullName)\bin\Hostx64\x64;$kit\bin\$sdkVer\x64;$env:Path"
                $env:LIB = "$($msvc.FullName)\lib\x64;$kit\Lib\$sdkVer\um\x64;$kit\Lib\$sdkVer\ucrt\x64"
                $env:INCLUDE = "$($msvc.FullName)\include;$kit\Include\$sdkVer\ucrt;$kit\Include\$sdkVer\shared;$kit\Include\$sdkVer\um"
            }
        }
    }

    if (-not $env:TAURI_SIGNING_PRIVATE_KEY) {
        $key = Join-Path $root '.keys\updater.key'
        if (-not (Test-Path $key)) { throw "Missing updater signing key: $key" }
        $env:TAURI_SIGNING_PRIVATE_KEY = $key
    }
    $pwFile = Join-Path $root '.keys\updater.password'
    if (-not $env:TAURI_SIGNING_PRIVATE_KEY_PASSWORD -and (Test-Path $pwFile)) {
        $env:TAURI_SIGNING_PRIVATE_KEY_PASSWORD = (Get-Content $pwFile -Raw).Trim()
    }

    Write-Host 'Building launcher + NSIS installer + updater signature...'
    $log = Join-Path $env:TEMP 'somevisuals-tauri-build.log'
    Push-Location 'launcher/src-tauri'
    npx --yes @tauri-apps/cli@2 build *> $log
    $code = $LASTEXITCODE
    Pop-Location
    if ($code -ne 0) {
        Get-Content $log -Tail 30
        throw 'Tauri build failed'
    }
}

$rel = 'launcher/src-tauri/target/release'
$setupSrc = Join-Path $rel "bundle\nsis\Some Visuals Launcher_${version}_x64-setup.exe"
$sigSrc = "$setupSrc.sig"
$portableSrc = Join-Path $rel 'some-visuals-launcher.exe'
foreach ($f in @($setupSrc, $sigSrc, $portableSrc)) {
    if (-not (Test-Path $f)) { throw "Missing build output: $f" }
}

$out = 'build/launcher'
$setupName = "SomeVisualsLauncher-Setup-$version.exe"
Copy-Item $setupSrc (Join-Path $out $setupName) -Force
Copy-Item $sigSrc (Join-Path $out "$setupName.sig") -Force
Copy-Item $portableSrc (Join-Path $out 'SomeVisualsLauncher-Tauri.exe') -Force
Copy-Item 'build/libs/some-visuals-1.21.11.jar' (Join-Path $out 'some-visuals-1.21.11.jar') -Force

$notesFile = Join-Path $out 'RELEASE_NOTES.txt'
$notes = ''
if (Test-Path $notesFile) {
    $notes = (Get-Content $notesFile -Raw -Encoding UTF8).Trim()
}

$sig = (Get-Content $sigSrc -Raw).Trim()
$url = "https://github.com/$repo/releases/download/$tag/$setupName"
$pubDate = (Get-Date).ToUniversalTime().ToString('yyyy-MM-ddTHH:mm:ssZ')
$manifest = [ordered]@{
    version   = $version
    notes     = $notes
    pub_date  = $pubDate
    platforms = [ordered]@{
        'windows-x86_64' = [ordered]@{
            signature = $sig
            url       = $url
        }
    }
}
$manifestJson = $manifest | ConvertTo-Json -Depth 6
Write-Utf8 (Join-Path $out 'latest.json') ($manifestJson + "`n")

$sumNames = @($setupName, 'SomeVisualsLauncher-Tauri.exe', 'some-visuals-1.21.11.jar', 'latest.json')
$sumLines = foreach ($name in $sumNames) {
    $hash = (Get-FileHash (Join-Path $out $name) -Algorithm SHA256).Hash.ToLower()
    "$hash  $name"
}
Write-Utf8 (Join-Path $out 'SHA256SUMS.txt') (($sumLines -join "`n") + "`n")

Write-Host 'Artifacts:'
$sumLines | ForEach-Object { Write-Host "  $_" }

if ($SkipRelease) {
    Write-Host 'Skipping GitHub release (-SkipRelease).'
    exit 0
}

$assets = @(
    (Join-Path $out $setupName),
    (Join-Path $out 'SomeVisualsLauncher-Tauri.exe'),
    (Join-Path $out 'some-visuals-1.21.11.jar'),
    (Join-Path $out 'latest.json'),
    (Join-Path $out 'SHA256SUMS.txt')
)
if (Test-Path (Join-Path $out 'INSTALL.txt')) { $assets += (Join-Path $out 'INSTALL.txt') }

& $gh release view $tag --repo $repo *> $null
$exists = ($LASTEXITCODE -eq 0)
if ($exists) {
    Write-Host "Uploading assets to existing release $tag..."
    & $gh release upload $tag --repo $repo --clobber @assets
    if ($LASTEXITCODE -ne 0) { throw 'gh release upload failed' }
} else {
    Write-Host "Creating GitHub release $tag..."
    $createArgs = @('release', 'create', $tag, '--repo', $repo, '--title', "Some Visuals Launcher $version")
    if ($notes) { $createArgs += @('--notes-file', $notesFile) } else { $createArgs += @('--notes', "Some Visuals Launcher $version") }
    $createArgs += $assets
    & $gh @createArgs
    if ($LASTEXITCODE -ne 0) { throw 'gh release create failed' }
}

Write-Host "Release URL: https://github.com/$repo/releases/tag/$tag"
Write-Host "Manifest:    https://github.com/$repo/releases/latest/download/latest.json"
