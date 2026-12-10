param(
    [switch]$Reconfigure,
    [int]$Parallel = [Environment]::ProcessorCount
)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
$srcDir = Join-Path $repo 'mobile_android\app\src\main\cpp'
$buildDir = Join-Path $repo '.work\android-m1-ninja'

$cmakeCandidates = @(
    'D:\android-build\sdk\cmake\3.22.1\bin\cmake.exe',
    'E:\song lutstudio\m1-work\cmake-3.22.1\bin\cmake.exe'
)
$cmake = $cmakeCandidates | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $cmake) { $cmake = (Get-Command cmake -ErrorAction Stop).Source }
$binDir = Split-Path $cmake -Parent
$ninja = Join-Path $binDir 'ninja.exe'
$ctest = Join-Path $binDir 'ctest.exe'

$vsEditions = @('Community', 'Professional', 'Enterprise', 'BuildTools', 'Preview')
$vcvars = $vsEditions | ForEach-Object {
    "C:\Program Files\Microsoft Visual Studio\2022\$_\VC\Auxiliary\Build\vcvars64.bat"
} | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $vcvars) { throw "Cannot locate Visual Studio 2022 vcvars64.bat" }

$sw = [System.Diagnostics.Stopwatch]::StartNew()
$needConfigure = $Reconfigure -or -not (Test-Path (Join-Path $buildDir 'build.ninja'))

$cmdParts = @("`"$vcvars`" >nul")
if ($needConfigure) {
    $cmdParts += "`"$cmake`" -S `"$srcDir`" -B `"$buildDir`" -G Ninja -DCMAKE_MAKE_PROGRAM=`"$ninja`" -DCMAKE_BUILD_TYPE=Release"
}
$cmdParts += "`"$cmake`" --build `"$buildDir`" --parallel $Parallel"
$cmdParts += "`"$ctest`" --test-dir `"$buildDir`" --parallel 4 --output-on-failure"

$joined = $cmdParts -join ' && '
cmd /c $joined
if ($LASTEXITCODE -ne 0) { throw "Native fast build/test failed with exit code $LASTEXITCODE" }
$sw.Stop()
$elapsedSec = [Math]::Round($sw.Elapsed.TotalSeconds, 3)
Write-Output ("NATIVE_FAST_OK: parallel={0} reconfigured={1} elapsed_s={2}" -f $Parallel, $needConfigure, $elapsedSec)
