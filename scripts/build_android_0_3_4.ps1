param([switch]$VerifyScreenshots)
$ErrorActionPreference='Stop'
$repo=Split-Path $PSScriptRoot -Parent
$work='E:\song lutstudio\m1-work'
$ndk=Join-Path $work 'android-ndk-r28c'
if(!(Test-Path "$ndk\toolchains\llvm\prebuilt\windows-x86_64\bin\clang++.exe")){throw 'NDK installation incomplete'}
$env:JAVA_HOME='D:\android-build\jdk'
$env:ANDROID_HOME='D:\android-build\sdk'
$env:GRADLE_USER_HOME="$work\gradle-home"
$env:ANDROID_USER_HOME="$work\android-home"
Remove-Item Env:ANDROID_SDK_HOME -ErrorAction SilentlyContinue
$env:TEMP="$work\tmp"
$env:TMP=$env:TEMP
$env:JAVA_TOOL_OPTIONS='-Duser.home="E:\song lutstudio\m1-work\user-home" -Djava.io.tmpdir="E:\song lutstudio\m1-work\tmp"'
@"
sdk.dir=D:/android-build/sdk
ndk.dir=E:/song lutstudio/m1-work/android-ndk-r28c
cmake.dir=E:/song lutstudio/m1-work/cmake-3.22.1
"@ | Set-Content "$repo\mobile_android\local.properties" -Encoding ascii
Push-Location "$repo\mobile_android"
try {
 $screenshots=if($VerifyScreenshots){'verifyPaparazziDebug'}else{'recordPaparazziDebug'}
 & 'D:\android-build\gradle-8.6\bin\gradle.bat' --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest $screenshots
 if($LASTEXITCODE){throw "Gradle failed with $LASTEXITCODE"}
} finally {Pop-Location}
