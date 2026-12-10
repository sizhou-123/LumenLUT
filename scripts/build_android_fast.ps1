param(
    [ValidateSet('native', 'quick', 'full')]
    [string]$Mode = 'quick',
    [switch]$NoDaemon,
    [switch]$RecordSnapshots,
    [switch]$ConfigCache,
    [string]$OutDir = ''
)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
$work = 'E:\song lutstudio\m1-work'
$cores = [Environment]::ProcessorCount

if ($Mode -eq 'native') {
    & (Join-Path $PSScriptRoot 'build_native_fast.ps1') -Parallel $cores
    exit $LASTEXITCODE
}

$gradleFile = Join-Path $repo 'mobile_android\app\build.gradle.kts'
$versionName = '0.7.0'
if (Test-Path $gradleFile) {
    $m = Select-String -Path $gradleFile -Pattern 'versionName\s*=\s*"([^"]+)"' | Select-Object -First 1
    if ($m) { $versionName = $m.Matches[0].Groups[1].Value }
}

if ([string]::IsNullOrWhiteSpace($OutDir)) {
    $OutDir = Join-Path $repo "dist\android-$versionName-phase-c"
}
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

$env:CMAKE_BUILD_PARALLEL_LEVEL = "$cores"
$env:JAVA_HOME = 'D:\android-build\jdk'
$env:ANDROID_HOME = 'D:\android-build\sdk'
$env:GRADLE_USER_HOME = "$work\gradle-home"
$env:ANDROID_USER_HOME = "$work\android-home"
Remove-Item Env:ANDROID_SDK_HOME -ErrorAction SilentlyContinue
$env:TEMP = "$work\tmp"
$env:TMP = $env:TEMP
$env:JAVA_TOOL_OPTIONS = '-Duser.home="E:\song lutstudio\m1-work\user-home" -Djava.io.tmpdir="E:\song lutstudio\m1-work\tmp"'

$gradleBat = 'D:\android-build\gradle-8.6\bin\gradle.bat'
$argsList = @()
if ($NoDaemon) { $argsList += '--no-daemon' } else { $argsList += '--daemon' }
$argsList += '--build-cache'
$argsList += '--parallel'
if ($ConfigCache) { $argsList += '--configuration-cache' }

if ($Mode -eq 'quick') {
    $argsList += '-PabiFilter=arm64-v8a'
    $argsList += 'testDebugUnitTest'
    $argsList += 'assembleDebug'
    $logFile = Join-Path $OutDir 'build-quick.log'
} else {
    $snapTask = if ($RecordSnapshots) { 'recordPaparazziDebug' } else { 'verifyPaparazziDebug' }
    $argsList += $snapTask
    $argsList += 'testDebugUnitTest'
    $argsList += 'assembleDebug'
    $argsList += 'assembleDebugAndroidTest'
    $logFile = Join-Path $OutDir 'build.log'
}

$sw = [System.Diagnostics.Stopwatch]::StartNew()
Push-Location (Join-Path $repo 'mobile_android')
try {
    $prevErr = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        & $gradleBat @argsList *> $logFile
        $gradleExit = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prevErr
    }
    if ($gradleExit -ne 0) { throw "Gradle ($Mode) failed with code $gradleExit; see $logFile" }
    $sw.Stop()
    $elapsedSec = [Math]::Round($sw.Elapsed.TotalSeconds, 3)

    $apkSrc = 'app\build\outputs\apk\debug\app-debug.apk'
    $apkName = if ($Mode -eq 'quick') { "SonyLUTStudio-$versionName-quick-arm64-debug.apk" } else { "SonyLUTStudio-$versionName-debug.apk" }
    $apkDst = Join-Path $OutDir $apkName
    Copy-Item -LiteralPath $apkSrc -Destination $apkDst -Force

    if ($Mode -eq 'full') {
        $testApkSrc = 'app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk'
        if (Test-Path $testApkSrc) {
            Copy-Item -LiteralPath $testApkSrc -Destination (Join-Path $OutDir "SonyLUTStudio-$versionName-androidTest.apk") -Force
        }
        $snaps = 'app\src\test\snapshots\images'
        $snapCopies = @{
            'studio.sonylut.android_CreativeToolsScreenshotTest_editorWithCreativeTools.png' = 'preview-editor.png'
            'studio.sonylut.android_StudioScreenshotTest_emptyEditor.png' = 'preview-empty.png'
            'studio.sonylut.android_ToneScreenshotTest_toneControls.png' = 'preview-tone.png'
            'studio.sonylut.android_ExportOptionsScreenshotTest_xiaomiSourceAndExportReceipt.png' = 'preview-export.png'
            'studio.sonylut.android_FullscreenPreviewScreenshotTest_fullscreenFit.png' = 'preview-fullscreen.png'
            'studio.sonylut.android_LandscapePreviewScreenshotTest_landscapeWithPreview.png' = 'preview-landscape.png'
            'studio.sonylut.android_PhaseBScreenshotTest_toneWithPhaseBControls.png' = 'preview-phaseb-tone.png'
            'studio.sonylut.android_PhaseBScreenshotTest_localMaskWorkbench.png' = 'preview-phaseb-masks.png'
        }
        foreach ($entry in $snapCopies.GetEnumerator()) {
            $srcSnap = Join-Path $snaps $entry.Key
            if (Test-Path $srcSnap) {
                Copy-Item -LiteralPath $srcSnap -Destination (Join-Path $OutDir $entry.Value) -Force
            }
        }
    }

    $hash = (Get-FileHash -Algorithm SHA256 -LiteralPath $apkDst).Hash.ToLower()
    $sizeMiB = [Math]::Round((Get-Item -LiteralPath $apkDst).Length / 1MB, 2)
    $xmlFiles = Get-ChildItem 'app\build\test-results\testDebugUnitTest\*.xml' -ErrorAction SilentlyContinue
    $tests = 0; $failures = 0; $errors = 0; $skipped = 0
    foreach ($x in $xmlFiles) {
        [xml]$doc = Get-Content -LiteralPath $x.FullName
        $tests += [int]$doc.testsuite.tests
        $failures += [int]$doc.testsuite.failures
        $errors += [int]$doc.testsuite.errors
        $skipped += [int]$doc.testsuite.skipped
    }
    Write-Output "BUILD_OK($Mode): $apkDst"
    Write-Output "ELAPSED_SEC: $elapsedSec (parallel=$cores daemon=$(-not $NoDaemon))"
    Write-Output "APK_SIZE_MIB: $sizeMiB"
    Write-Output "APK_SHA256: $hash"
    Write-Output "UNIT_TESTS: total=$tests failures=$failures errors=$errors skipped=$skipped"
} finally {
    Pop-Location
}
