param([Parameter(Mandatory=$true)][string]$DeviceSerial)
$ErrorActionPreference='Stop'
$repo=Split-Path $PSScriptRoot -Parent
$adb='D:\android-build\sdk\platform-tools\adb.exe'
$env:ANDROID_USER_HOME='E:\song lutstudio\m1-work\android-home'
Remove-Item Env:ANDROID_SDK_HOME -ErrorAction SilentlyContinue
function Invoke-DeviceAdb([string[]]$AdbArguments) {
    $result=& $adb -s $DeviceSerial @AdbArguments 2>&1
    if($LASTEXITCODE){throw ($result -join "`n")}
    return $result
}
Invoke-DeviceAdb @('get-state')
Invoke-DeviceAdb @('install','-r',"$repo\dist\android-0.3.2\SonyLUTStudio-0.3.2-debug.apk")
Invoke-DeviceAdb @('install','-r',"$repo\dist\android-0.3.2\SonyLUTStudio-0.3.2-tests.apk")
$result=Invoke-DeviceAdb @('shell','am','instrument','-w','studio.sonylut.android.test/androidx.test.runner.AndroidJUnitRunner')
$result
if(($result -join "`n") -notmatch 'OK \(10 tests\)'){throw '设备测试未全部通过，请保留完整输出检查原因'}
