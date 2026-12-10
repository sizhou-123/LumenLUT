@echo off
setlocal
cd /d "%~dp0..\.."
set "BASE=%CD%"
set "TEMP=%BASE%\.work\tmp"
set "TMP=%TEMP%"
if not exist "%TEMP%" mkdir "%TEMP%"
set "PY=%BASE%\.venv\Scripts\python.exe"
if not defined VSINSTALLDIR set "VSINSTALLDIR=C:\Program Files\Microsoft Visual Studio\2022\Community"
if not defined VCToolsInstallDir call "%VSINSTALLDIR%\VC\Auxiliary\Build\vcvars64.bat"
set /p VCVER=<"%VSINSTALLDIR%\VC\Auxiliary\Build\Microsoft.VCToolsVersion.default.txt"
set "VCDIR=%VSINSTALLDIR%\VC\Tools\MSVC\%VCVER%"
set "KITS=%ProgramFiles(x86)%\Windows Kits\10"
for /f "delims=" %%K in ('dir /b /ad /o-n "%KITS%\Include\10.*"') do if not defined SDKVER set "SDKVER=%%K"
set "PATH=%BASE%\.venv\Scripts;%VCDIR%\bin\Hostx64\x64;%KITS%\bin\%SDKVER%\x64;%PATH%"
set "LIB=%VCDIR%\lib\x64;%KITS%\Lib\%SDKVER%\um\x64;%KITS%\Lib\%SDKVER%\ucrt\x64;%LIB%"
set "INCLUDE=%VCDIR%\include;%KITS%\Include\%SDKVER%\um;%KITS%\Include\%SDKVER%\ucrt;%KITS%\Include\%SDKVER%\shared;%INCLUDE%"
set "BIND=%BASE%\.venv\Lib\site-packages\pybind11\share\cmake\pybind11"
set "FLAVOR=offline"
if defined CRSDK_INCLUDE set "FLAVOR=sdk"
set "BUILD=%BASE%\.work\crsdk-%FLAVOR%"
cmake --fresh -DCMAKE_CXX_COMPILER=cl -S desktop_windows/crsdk_bridge -B "%BUILD%" -G Ninja "-DCMAKE_BUILD_TYPE=Release" "-DPython_EXECUTABLE=%PY%" "-Dpybind11_DIR=%BIND%" "-DCRSDK_INCLUDE=%CRSDK_INCLUDE%" "-DCRSDK_IMPLIB=%CRSDK_IMPLIB%"
if errorlevel 1 exit /b 1
cmake --build "%BUILD%"
if errorlevel 1 exit /b 1
ctest --test-dir "%BUILD%" --output-on-failure
if errorlevel 1 exit /b 1
cmake --install "%BUILD%" --prefix "%BASE%\dist\bridge-%FLAVOR%"
exit /b %errorlevel%


