$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
$work = 'E:\song lutstudio\m1-work'
$out = Join-Path $repo 'dist\android-0.3.10-bundled-luts'
New-Item -ItemType Directory -Force -Path $out | Out-Null
$env:CMAKE_BUILD_PARALLEL_LEVEL = '4'
$env:JAVA_HOME = 'D:\android-build\jdk'
$env:ANDROID_HOME = 'D:\android-build\sdk'
$env:GRADLE_USER_HOME = "$work\gradle-home"
$env:ANDROID_USER_HOME = "$work\android-home"
Remove-Item Env:ANDROID_SDK_HOME -ErrorAction SilentlyContinue
$env:TEMP = "$work\tmp"
$env:TMP = $env:TEMP
$env:JAVA_TOOL_OPTIONS = '-Duser.home="E:\song lutstudio\m1-work\user-home" -Djava.io.tmpdir="E:\song lutstudio\m1-work\tmp"'
Push-Location (Join-Path $repo 'mobile_android')
try {
    & 'D:\android-build\gradle-8.6\bin\gradle.bat' --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest verifyPaparazziDebug *> (Join-Path $out 'build.log')
    if ($LASTEXITCODE) { throw "Gradle failed; see $out\build.log" }
    Copy-Item -LiteralPath 'app\build\outputs\apk\debug\app-debug.apk' -Destination (Join-Path $out 'SonyLUTStudio-0.3.10-debug.apk')
    Write-Output "BUILD_OK: $out"
} finally { Pop-Location }





