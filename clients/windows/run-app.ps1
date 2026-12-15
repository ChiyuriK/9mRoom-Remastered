# Run the Windows WPF client
$ErrorActionPreference = 'Stop'

$root = Resolve-Path (Join-Path $PSScriptRoot '..\..')
$exe = Join-Path $PSScriptRoot 'src\NineMRoom.Client.App\bin\Debug\net8.0-windows10.0.19041.0\NineMRoom.Client.App.exe'

if (-not (Test-Path $exe)) {
    throw "Not built yet. Run .\build.ps1 first."
}

$localDotnet = Join-Path $root '.tools\dotnet'
if (Test-Path (Join-Path $localDotnet 'dotnet.exe')) {
    $env:DOTNET_ROOT = $localDotnet
}
if (-not $env:DOTNET_ROLL_FORWARD) {
    $env:DOTNET_ROLL_FORWARD = 'Major'
}

& $exe @args
