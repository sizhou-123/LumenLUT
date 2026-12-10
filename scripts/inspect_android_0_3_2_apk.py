"""Package 0.3.2 only after checking APKs, native continuity and local test results."""
from pathlib import Path
import hashlib
import json
import re
import shutil
import struct
import subprocess
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "dist/android-0.3.2"
WORK = Path(r"E:\song lutstudio\export-quality-work-20261202")
TOOLS = Path(r"D:\android-build\sdk\build-tools\34.0.0")
JAVA = Path(r"D:\android-build\jdk\bin\java.exe")


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def signature(path):
    result = subprocess.run(
        [str(JAVA), "-jar", str(TOOLS / "lib/apksigner.jar"), "verify", "--verbose", "--print-certs", str(path)],
        capture_output=True, text=True, check=True,
    )
    assert "Verified using v2 scheme (APK Signature Scheme v2): true" in result.stdout
    cert = re.search(r"Signer #1 certificate SHA-256 digest: (\w+)", result.stdout)
    assert cert
    return cert.group(1), result.stdout


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    apk = ROOT / "mobile_android/app/build/outputs/apk/debug/app-debug.apk"
    test_apk = ROOT / "mobile_android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
    previous = ROOT / "dist/android-0.3.1/SonyLUTStudio-0.3.1-debug.apk"
    badging = subprocess.run([str(TOOLS / "aapt.exe"), "dump", "badging", str(apk)],
                             capture_output=True, text=True, encoding="utf-8", check=True).stdout
    assert "name='studio.sonylut.android' versionCode='7' versionName='0.3.2'" in badging
    native = {}
    with zipfile.ZipFile(apk) as archive, zipfile.ZipFile(previous) as old:
        assert archive.read("assets/srgb.icc") == (ROOT / "mobile_android/app/src/main/assets/srgb.icc").read_bytes()
        assert "classes.dex" in archive.namelist()
        for abi, machine in [("arm64-v8a", 183), ("x86_64", 62)]:
            name = f"lib/{abi}/libsony_lut.so"
            data = archive.read(name)
            assert data[:4] == b"\x7fELF" and struct.unpack_from("<H", data, 18)[0] == machine
            for symbol in [b"NativeCore_version", b"NativeCore_renderPixel", b"NativeCore_inspectRaw",
                           b"NativeCore_renderFile", b"NativeCore_cancelJob", b"NativeCore_createJob", b"NativeCore_releaseJob"]:
                assert symbol in data
            assert b"0.21.4" in data
            assert b"Invalid JPEG quality" in data
            native[abi] = {"sha256": hashlib.sha256(data).hexdigest(), "jpeg_quality_validation_present": True}
    cert, verification = signature(apk)
    test_cert, test_verification = signature(test_apk)
    previous_cert, _ = signature(previous)
    assert cert == previous_cert == test_cert
    suites = [ET.parse(p).getroot() for p in (ROOT / "mobile_android/app/build/test-results/testDebugUnitTest").glob("TEST-*.xml")]
    assert suites
    counts = {key: sum(int(s.get(key, 0)) for s in suites) for key in ["tests", "failures", "errors", "skipped"]}
    assert counts["tests"] == 40 and counts["failures"] == counts["errors"] == counts["skipped"] == 0
    assert "BUILD SUCCESSFUL" in (WORK / "android-build.log").read_text(encoding="utf-8-sig")
    assert "150 passed" in (WORK / "python-regression.log").read_text(encoding="utf-8-sig")
    assert "100% tests passed" in (WORK / "ctest.log").read_text(encoding="utf-8-sig")
    qualities = json.loads((WORK / "quality-check/quality-report.json").read_text(encoding="utf-8"))
    assert [case["quality"] for case in qualities["quality_cases"]] == [95, 98, 100]
    assert qualities["source_unchanged"] and qualities["default_identical_to_95"]
    assert json.loads((WORK / "source-info-host.json").read_text(encoding="utf-8"))["saved_lut_and_quality_restored"]
    with zipfile.ZipFile(apk) as archive:
        dex = b"".join(archive.read(name) for name in archive.namelist() if name.endswith(".dex"))
        for value in [b"jpegQuality", b"ImportLibrary", b"ExportReceipt", b"inspectSourceFile"]:
            assert value in dex
    assert json.loads((ROOT / ".work/android-m2-tests/report.json").read_text())["raw_unchanged"]
    shutil.copy2(apk, OUT / "SonyLUTStudio-0.3.2-debug.apk")
    shutil.copy2(test_apk, OUT / "SonyLUTStudio-0.3.2-tests.apk")
    for name in ["LibRaw-0.21.4-source.tar.gz", "libjpeg-turbo-3.0.4-source.tar.gz"]:
        shutil.copy2(ROOT / "dist/android-m2" / name, OUT / name)
    shutil.copytree(ROOT / "mobile_android/app/src/main/assets/licenses", OUT / "licenses", dirs_exist_ok=True)
    shutil.copytree(ROOT / "mobile_android/app/src/test/snapshots/images", OUT / "screenshots", dirs_exist_ok=True)
    shutil.copytree(ROOT / "mobile_android/app/build/test-results/testDebugUnitTest", OUT / "unit-test-results", dirs_exist_ok=True)
    shutil.copy2(ROOT / "docs/android-0.3.2-export-quality.md", OUT / "安装与验收说明.md")
    for name in ["android-build.log", "python-regression.log", "ctest.log", "source-info-host.log", "source-info-host.json", "raw-regression.log"]:
        shutil.copy2(WORK / name, OUT / name)
    shutil.copy2(ROOT / ".work/android-m2-tests/report.json", OUT / "raw-image-tests.json")
    shutil.copy2(WORK / "quality-check/quality-report.json", OUT / "quality-report.json")
    (OUT / "signature-verification.txt").write_text(verification + "\nTest APK:\n" + test_verification, encoding="utf-8")
    (OUT / "apk-badging.txt").write_text(badging, encoding="utf-8")
    report = {"version": "0.3.2", "version_code": 7, "apk_sha256": digest(apk),
              "test_apk_sha256": digest(test_apk), "certificate_sha256": cert,
              "native_libraries": native, "jvm_tests": counts,
              "python_tests": 150, "instrumentation_tests": {"compiled": 10, "executed": False},
              "hardware": "UNVERIFIED_ON_HARDWARE"}
    (OUT / "apk-verification.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(json.dumps(report, ensure_ascii=False))


if __name__ == "__main__":
    main()
