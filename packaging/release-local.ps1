# Build local Release packages for Windows, Android, and Server into dist/
param(
    [string]$Version = '1.3.0',
    [switch]$Offline
)

$ErrorActionPreference = 'Stop'

$root = Resolve-Path (Join-Path $PSScriptRoot '..')
$tools = Join-Path $root '.tools'
$dist = Join-Path $root 'dist'

$env:DOTNET_CLI_HOME = Join-Path $tools 'home'
$env:NUGET_PACKAGES = Join-Path $tools 'nuget'
$env:APPDATA = Join-Path $tools 'appdata'
$env:LOCALAPPDATA = Join-Path $tools 'localappdata'
$env:TMP = Join-Path $tools 'temp'
$env:TEMP = $env:TMP
$env:DOTNET_CLI_TELEMETRY_OPTOUT = '1'
$env:DOTNET_NOLOGO = '1'

New-Item -ItemType Directory -Force -Path $env:DOTNET_CLI_HOME, $env:NUGET_PACKAGES, $env:APPDATA, $env:LOCALAPPDATA, $env:TMP | Out-Null

$dotnet = Join-Path $tools 'dotnet\dotnet.exe'
if (-not (Test-Path $dotnet)) {
    $dotnet = (Get-Command dotnet).Source
}

if (Test-Path $dist) {
    Remove-Item $dist -Recurse -Force
}
New-Item -ItemType Directory -Force -Path $dist | Out-Null

& powershell.exe -NoProfile -ExecutionPolicy Bypass -File (Join-Path $root 'design\generate-tokens.ps1')
if ($LASTEXITCODE -ne 0) { throw 'Token generation failed' }

$winPublish = Join-Path $dist 'win-client'
$winZip = Join-Path $dist "9mRoom-Remastered-$Version-win-x64.zip"
$publishArgs = @(
    'publish', (Join-Path $root 'clients\windows\src\NineMRoom.Client.App\NineMRoom.Client.App.csproj'),
    '-c', 'Release',
    '-r', 'win-x64',
    '--self-contained', 'true',
    '-p:PublishSingleFile=false',
    '-p:DebugType=None',
    '-p:DebugSymbols=false',
    "-p:Version=$Version",
    '-o', $winPublish
)
if ($Offline) { $publishArgs += '--no-restore' }

& $dotnet @publishArgs
if ($LASTEXITCODE -ne 0) { throw 'Windows publish failed' }

Copy-Item (Join-Path $root 'clients\windows\9mRoom.cmd') $winPublish -Force
Compress-Archive -Path (Join-Path $winPublish '*') -DestinationPath $winZip -CompressionLevel Optimal -Force

$srvPublish = Join-Path $dist 'server-win'
$srvZip = Join-Path $dist "9mRoom-Remastered-Server-$Version-win-x64.zip"
$srvArgs = @(
    'publish', (Join-Path $root 'server\NineMRoom.Server.csproj'),
    '-c', 'Release',
    '-r', 'win-x64',
    '--self-contained', 'true',
    '-p:PublishSingleFile=false',
    '-p:DebugType=None',
    '-p:DebugSymbols=false',
    "-p:Version=$Version",
    '-o', $srvPublish
)
if ($Offline) { $srvArgs += '--no-restore' }

& $dotnet @srvArgs
if ($LASTEXITCODE -ne 0) { throw 'Server publish failed' }
Compress-Archive -Path (Join-Path $srvPublish '*') -DestinationPath $srvZip -CompressionLevel Optimal -Force

$androidArgs = @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', (Join-Path $root 'clients\android\build.ps1'), 'assembleRelease', '--no-daemon')
if ($Offline) { $androidArgs += @('--offline', '-x', 'lintVitalAnalyzeRelease', '-x', 'lintVitalReportRelease', '-x', 'lintVitalRelease') }
& powershell.exe @androidArgs
if ($LASTEXITCODE -ne 0) { throw 'Android release build failed' }

$apkSrc = Join-Path $root 'clients\android\app\build\outputs\apk\release\app-release.apk'
$apkDst = Join-Path $dist "9mRoom-Remastered-$Version-android.apk"
Copy-Item $apkSrc $apkDst -Force

$sums = foreach ($f in @($winZip, $srvZip, $apkDst)) {
    "$((Get-FileHash $f -Algorithm SHA256).Hash)  $([System.IO.Path]::GetFileName($f))"
}
Set-Content -Path (Join-Path $dist 'SHA256SUMS.txt') -Value $sums -Encoding ASCII

Write-Host "Release $Version packages created in $dist"
Get-ChildItem $dist -File | Select-Object Name, Length
