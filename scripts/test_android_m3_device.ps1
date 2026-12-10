param([Parameter(Mandatory=$true)][string]$DeviceSerial)
$ErrorActionPreference='Stop'
$repo=Split-Path $PSScriptRoot -Parent
$adb='D:\android-build\sdk\platform-tools\adb.exe'
$env:ANDROID_USER_HOME='E:\song lutstudio\m1-work\android-home'
$env:ANDROID_SDK_HOME='E:\song lutstudio\m1-work\user-home'
function Invoke-DeviceAdb([string[]]$AdbArguments) {
    $result=& $adb -s $DeviceSerial @AdbArguments 2>&1
    if($LASTEXITCODE){throw ($result -join "`n")}
    return $result
}
Invoke-DeviceAdb @('get-state')
Invoke-DeviceAdb @('install','-r',"$repo\dist\android-m3\SonyLUTStudio-M3-debug.apk")
Invoke-DeviceAdb @('install','-r',"$repo\dist\android-m3\SonyLUTStudio-M3-tests.apk")
$result=Invoke-DeviceAdb @('shell','am','instrument','-w','studio.sonylut.android.test/androidx.test.runner.AndroidJUnitRunner')
$result
if(($result -join "`n") -notmatch 'OK \(6 tests\)'){throw '设备测试未全部通过，请保留完整输出检查原因'}
