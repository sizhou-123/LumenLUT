$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
$work = 'E:\song lutstudio\m1-work'
$out = Join-Path $repo 'dist\android-0.3.13-liquid-porcelain'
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
    & 'D:\android-build\gradle-8.6\bin\gradle.bat' --no-daemon recordPaparazziDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest *> (Join-Path $out 'build.log')
    if ($LASTEXITCODE) { throw "Gradle failed; see $out\build.log" }
    $apkSrc = 'app\build\outputs\apk\debug\app-debug.apk'
    $apkDst = Join-Path $out 'SonyLUTStudio-0.3.13-debug.apk'
    Copy-Item -LiteralPath $apkSrc -Destination $apkDst -Force
    $snaps = 'app\src\test\snapshots\images'
    Copy-Item -LiteralPath (Join-Path $snaps 'studio.sonylut.android_CreativeToolsScreenshotTest_editorWithCreativeTools.png') -Destination (Join-Path $out 'preview-editor.png') -Force
    Copy-Item -LiteralPath (Join-Path $snaps 'studio.sonylut.android_StudioScreenshotTest_emptyEditor.png') -Destination (Join-Path $out 'preview-empty.png') -Force
    Copy-Item -LiteralPath (Join-Path $snaps 'studio.sonylut.android_ToneScreenshotTest_toneControls.png') -Destination (Join-Path $out 'preview-tone.png') -Force
    Copy-Item -LiteralPath (Join-Path $snaps 'studio.sonylut.android_ExportOptionsScreenshotTest_xiaomiSourceAndExportReceipt.png') -Destination (Join-Path $out 'preview-export.png') -Force
    Copy-Item -LiteralPath (Join-Path $snaps 'studio.sonylut.android_FullscreenPreviewScreenshotTest_fullscreenFit.png') -Destination (Join-Path $out 'preview-fullscreen.png') -Force
    Copy-Item -LiteralPath (Join-Path $snaps 'studio.sonylut.android_LandscapePreviewScreenshotTest_landscapeWithPreview.png') -Destination (Join-Path $out 'preview-landscape.png') -Force
    $hash = (Get-FileHash -Algorithm SHA256 -LiteralPath $apkDst).Hash.ToLower()
    $sizeMiB = [Math]::Round((Get-Item -LiteralPath $apkDst).Length / 1MB, 2)
    $xmlFiles = Get-ChildItem 'app\build\test-results\testDebugUnitTest\*.xml'
    $tests = 0; $failures = 0; $errors = 0; $skipped = 0
    foreach ($x in $xmlFiles) {
        [xml]$doc = Get-Content -LiteralPath $x.FullName
        $tests += [int]$doc.testsuite.tests
        $failures += [int]$doc.testsuite.failures
        $errors += [int]$doc.testsuite.errors
        $skipped += [int]$doc.testsuite.skipped
    }
    Write-Output "BUILD_OK: $apkDst"
    Write-Output "APK_SIZE_MIB: $sizeMiB"
    Write-Output "APK_SHA256: $hash"
    Write-Output "UNIT_TESTS: total=$tests failures=$failures errors=$errors skipped=$skipped"
} finally { Pop-Location }
