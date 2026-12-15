$repoRoot = Resolve-Path (Join-Path $PSScriptRoot '..\..')
$toolsAndroid = Join-Path $repoRoot '.tools\android'

if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
    $javaCandidates = @(
        (Join-Path $toolsAndroid 'jdk'),
        'D:\Projects\AndroidTools\java\jdk-17.0.20.1+1',
        'C:\Program Files\Android\Android Studio\jbr',
        'C:\Program Files\Java\jdk-17',
        'C:\Program Files\Java\jdk-20',
        'C:\Program Files\Java\jdk-21'
    )
    foreach ($candidate in $javaCandidates) {
        if (Test-Path (Join-Path $candidate 'bin\java.exe')) {
            $env:JAVA_HOME = $candidate
            break
        }
    }
}

if (-not $env:ANDROID_HOME -or -not (Test-Path $env:ANDROID_HOME)) {
    $sdkCandidates = @(
        (Join-Path $toolsAndroid 'sdk'),
        'D:\Projects\AndroidTools\sdk',
        (Join-Path $env:LOCALAPPDATA 'Android\Sdk')
    )
    foreach ($candidate in $sdkCandidates) {
        if (Test-Path $candidate) {
            $env:ANDROID_HOME = $candidate
            break
        }
    }
}

$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:GRADLE_USER_HOME = Join-Path $toolsAndroid 'gradle-cache'
$env:ANDROID_USER_HOME = Join-Path $toolsAndroid 'android-user'
$env:Path = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:ANDROID_HOME\cmdline-tools\latest\bin;$env:Path"
