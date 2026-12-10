"""Probe the developer toolchain without contacting the camera."""

import argparse
import os
import platform
import shutil
import struct
import subprocess
import sys
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
WORK = ROOT / ".work"
ANDROID_TOOLS = Path("D:/android-build")


def first_path(*paths, directory=False):
    for path in paths:
        if path:
            candidate = Path(path)
            if directory and candidate.is_dir() or not directory and candidate.is_file():
                return candidate
    return None


def run(executable, *args, env=None):
    if not executable:
        return None, "未发现"
    try:
        process = subprocess.run(
            [str(executable), *args], capture_output=True, text=True,
            errors="replace", timeout=25, cwd=ROOT, env=env,
        )
    except (OSError, subprocess.TimeoutExpired) as error:
        return None, f"探测失败 / {error}"
    lines = (process.stdout + "\n" + process.stderr).strip().splitlines()
    if process.returncode != 0:
        return None, f"退出码 {process.returncode} / {' '.join(lines[:2])}"
    return lines, " / ".join(line.strip() for line in lines[:3] if line.strip())


def environment_report(crsdk_root):
    env = os.environ.copy()
    scratch = WORK / "tmp"
    scratch.mkdir(parents=True, exist_ok=True)
    env.update(TEMP=str(scratch), TMP=str(scratch), GRADLE_USER_HOME=str(WORK / "gradle-home"))
    os_name = platform.platform()
    python_bits = struct.calcsize("P") * 8
    py_ok = sys.version_info >= (3, 11) and python_bits == 64
    rows = {
        "操作系统": f"{os_name} / {platform.machine()}",
        "Python": f"{platform.python_version()} / {python_bits} 位 / {sys.executable} / "
                  f"{'满足 Phase 0' if py_ok else '需要 Python 3.11+ 64 位'}",
        "Git": run(shutil.which("git"), "--version", env=env)[1],
    }
    programs_x86 = Path(os.environ.get("ProgramFiles(x86)", "C:/Program Files (x86)"))
    vswhere = programs_x86 / "Microsoft Visual Studio/Installer/vswhere.exe"
    vs_paths, _ = run(first_path(vswhere), "-products", "*", "-requires",
                     "Microsoft.VisualStudio.Component.VC.Tools.x86.x64",
                     "-property", "installationPath", env=env)
    vs_root = Path(os.environ.get("ProgramFiles","C:/Program Files"))/"Microsoft Visual Studio/2022"
    vs_paths = list(vs_paths or []) + [str(vs_root/edition) for edition in ("Community","Professional","Enterprise","BuildTools","Preview") if (vs_root/edition).is_dir()]
    compilers = [p for folder in vs_paths for p in Path(folder).glob("VC/Tools/MSVC/*/bin/Hostx64/x64/cl.exe")]
    compiler = first_path(shutil.which("cl"), shutil.which("clang++"), shutil.which("g++"), *compilers)
    rows["C++ 编译器"] = str(compiler) if compiler else (
        f"发现 MSVC 安装 / {vs_paths[0]}" if vs_paths else "PATH 和已注册的 VS C++ 工具中未发现"
    )
    vs_cmake = [
        Path(folder) / "Common7/IDE/CommonExtensions/Microsoft/CMake/CMake/bin/cmake.exe"
        for folder in (vs_paths or [])
    ]
    cmake = first_path(shutil.which("cmake"), Path("E:/CMake/bin/cmake.exe"), *vs_cmake)
    rows["CMake"] = run(cmake, "--version", env=env)[1]
    java_home = os.environ.get("JAVA_HOME")
    java = first_path(
        Path(java_home) / "bin/java.exe" if java_home else None,
        shutil.which("java"), ANDROID_TOOLS / "jdk/bin/java.exe",
    )
    if java:
        env["JAVA_HOME"] = str(java.parent.parent)
    rows["JDK"] = f"{run(java, '-version', env=env)[1]} / {java}" if java else "未发现"
    sdk = first_path(
        env.get("ANDROID_HOME"), env.get("ANDROID_SDK_ROOT"), "E:/Android/Sdk",
        Path(env.get("LOCALAPPDATA", str(WORK))) / "Android/Sdk",
        ANDROID_TOOLS / "sdk", directory=True,
    )
    if sdk:
        platforms = sorted(p.name for p in (sdk / "platforms").glob("android-*") if (p / "android.jar").is_file())
        tools = sorted(p.name for p in (sdk / "build-tools").glob("*") if p.is_dir())
        rows["Android SDK"] = f"{sdk} / 平台 {', '.join(platforms) or '未知'} / Build Tools {', '.join(tools) or '未知'}"
    else:
        rows["Android SDK"] = "未发现"
    adb = first_path(shutil.which("adb"), sdk / "platform-tools/adb.exe" if sdk else None)
    rows["ADB"] = run(adb, "version", env=env)[1]
    gradle = first_path(shutil.which("gradle"), ANDROID_TOOLS / "gradle-8.6/bin/gradle.bat")
    gradle_lines, gradle_result = run(gradle, "--version", env=env)
    rows["Gradle"] = f"{next((line for line in gradle_lines if line.startswith('Gradle ')), gradle_result)} / {gradle}" if gradle_lines else gradle_result
    crsdk = first_path(crsdk_root, env.get("SONY_CRSDK_ROOT"), env.get("CRSDK_ROOT"),
                       "E:/Sony/CameraRemoteSDK", ROOT / "external/CrSDK", directory=True)
    if crsdk:
        fingerprints = ("Cr_Core.dll", "CameraRemote_SDK.h")
        found = [name for name in fingerprints
                 if any(crsdk.glob(name)) or any(crsdk.glob(f"*/{name}")) or any(crsdk.glob(f"*/*/{name}"))]
        rows["Sony CrSDK"] = f"{crsdk} / {', '.join(found) or '未识别常见 SDK 文件'} / 链接待测"
    else:
        rows["Sony CrSDK"] = "配置项和约定目录中未发现，可用 --crsdk-root 指定外部路径"
    return rows, py_ok


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--crsdk-root", type=Path)
    parser.add_argument("--save", type=Path, help="Write a Markdown environment report")
    args = parser.parse_args()
    rows, py_ok = environment_report(args.crsdk_root)
    body = "\n".join(f"- **{key}** / {value}" for key, value in rows.items())
    report = (
        "# Phase 0 环境报告\n\n" + body +
        "\n\n本次只探测开发工具。原生工具链、Sony SDK 链接和 Android 应用构建留在对应阶段。\n"
    )
    print(report, end="")
    if args.save:
        args.save.write_text(report, encoding="utf-8")
    return 0 if py_ok else 1


if __name__ == "__main__":
    raise SystemExit(main())

