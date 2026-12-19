$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$jar = Join-Path $root 'build\libs\some-visuals-1.21.11.jar'
if (!(Test-Path $jar)) { throw 'Build the Some Visuals mod first.' }
$out = Join-Path $root 'build\launcher'
New-Item -ItemType Directory -Force $out | Out-Null
$compiler = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
$logo = Join-Path $root 'src\client\resources\assets\somevisuals\textures\logo.png'
& $compiler /nologo /target:winexe /codepage:65001 /optimize+ /r:System.Windows.Forms.dll /r:System.Drawing.dll /r:System.Web.Extensions.dll "/resource:$jar,SomeVisuals.jar" "/resource:$logo,Logo.png" "/out:$out\SomeVisualsLauncher.exe" (Join-Path $PSScriptRoot 'Launcher.cs') (Join-Path $PSScriptRoot 'Library.cs')
if ($LASTEXITCODE -ne 0) { throw 'Launcher compilation failed.' }
