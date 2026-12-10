"""Verify native libraries and preserve an auditable M1 delivery."""
import hashlib
import json
import shutil
import struct
import tarfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
apk = ROOT / "mobile_android/app/build/outputs/apk/debug/app-debug.apk"
out = ROOT / "dist/android-m2"
out.mkdir(parents=True, exist_ok=True)
checks = {}
with zipfile.ZipFile(apk) as archive:
    for abi, machine in [("arm64-v8a", 183), ("x86_64", 62)]:
        name = f"lib/{abi}/libsony_lut.so"
        data = archive.read(name)
        assert data[:4] == b"\x7fELF"
        assert struct.unpack_from("<H", data, 18)[0] == machine
        for symbol in [b"NativeCore_version", b"NativeCore_renderPixel", b"NativeCore_inspectRaw", b"NativeCore_renderFile", b"NativeCore_cancelJob"]:
            assert symbol in data, symbol
        assert b"0.21.4" in data
        checks[abi] = {"bytes": len(data), "sha256": hashlib.sha256(data).hexdigest()}
        # CMake uses the default static C++ runtime for this single shared library.
shutil.copy2(apk, out / "SonyLUTStudio-M2-debug.apk")
with tarfile.open(out / "LibRaw-0.21.4-source.tar.gz", "w:gz") as archive:
    archive.add(ROOT / "mobile_android/third_party/LibRaw", arcname="LibRaw-0.21.4")
report = {"apk_sha256": hashlib.sha256(apk.read_bytes()).hexdigest(), "native_libraries": checks,
          "hardware": "UNVERIFIED_ON_HARDWARE"}
(out / "apk-verification.json").write_text(json.dumps(report, indent=2))
print(json.dumps(report, indent=2))

with tarfile.open(out / "libjpeg-turbo-3.0.4-source.tar.gz", "w:gz") as archive:
    archive.add(ROOT / "mobile_android/third_party/libjpeg-turbo", arcname="libjpeg-turbo-3.0.4")
shutil.copy2(ROOT / "mobile_android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk",out / "SonyLUTStudio-M2-tests.apk")
