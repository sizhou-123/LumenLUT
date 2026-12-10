"""Package verified local builds without asserting unperformed device acceptance."""
from pathlib import Path
import subprocess, zipfile, hashlib, json, shutil, re
import xml.etree.ElementTree as ET
R=Path(__file__).resolve().parents[1]
W=Path(r'E:\song lutstudio\adjustments-work-20261202')
O=R/'dist/android-0.3.4'
O.mkdir(exist_ok=True)
apk=R/'mobile_android/app/build/outputs/apk/debug/app-debug.apk'
previous=R/'dist/android-0.3.3/SonyLUTStudio-0.3.3-debug.apk'
java=r'D:\android-build\jdk\bin\java.exe'
aapt=r'D:\android-build\sdk\build-tools\34.0.0\aapt.exe'
signer=r'D:\android-build\sdk\build-tools\34.0.0\lib\apksigner.jar'
def sign(p):
    result=subprocess.run([java,'-Duser.home=E:/song lutstudio/m1-work/user-home','-jar',signer,'verify','--verbose','--print-certs',str(p)],capture_output=True,text=True,check=True)
    assert 'Verified using v2 scheme (APK Signature Scheme v2): true' in result.stdout
    return re.search(r'Signer #1 certificate SHA-256 digest: (\w+)',result.stdout).group(1),result.stdout
cert,signature=sign(apk)
assert cert==sign(previous)[0]
badging=subprocess.run([aapt,'dump','badging',str(apk)],capture_output=True,text=True,encoding='utf-8',check=True).stdout
assert "versionCode='9' versionName='0.3.4'" in badging
assert "name='studio.sonylut.android'" in badging
assert 'application-icon-' in badging
with zipfile.ZipFile(apk) as z:
    icons=[n for n in z.namelist() if 'ic_launcher' in n]
    assert len(icons)>=16
    for abi in ['arm64-v8a','x86_64']: assert len(z.read(f'lib/{abi}/libsony_lut.so'))>10000
    dex=b''.join(z.read(n) for n in z.namelist() if n.endswith('.dex'))
    for name in [b'QuickTone',b'contrast',b'saturation',b'ImportLibrary',b'jpegQuality']: assert name in dex
tests=[]
for p in (R/'mobile_android/app/build/test-results/testDebugUnitTest').glob('TEST-*.xml'):
    t=ET.parse(p).getroot()
    assert int(t.attrib['failures'])==0 and int(t.attrib['errors'])==0
    tests.append({'suite':t.attrib['name'],'tests':int(t.attrib['tests'])})
assert sum(t['tests'] for t in tests)>=44
assert 'BUILD SUCCESSFUL' in (W/'android-build.log').read_text(encoding='utf-8-sig')
ctest=subprocess.run([str(R/'.venv/Scripts/ctest.exe'),'--test-dir',str(R/'.work/android-m1-ninja'),'--output-on-failure'],capture_output=True,text=True,check=True)
neutral=W/'tone-output/neutral.jpg'
old=Path(r'E:\song lutstudio\export-quality-work-20261202\quality-check\quality-95.jpg')
assert neutral.read_bytes()==old.read_bytes()
shutil.copy2(apk,O/'SonyLUTStudio-0.3.4-debug.apk')
shutil.copy2(R/'mobile_android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk',O/'SonyLUTStudio-0.3.4-androidTest.apk')
for name in ['android-build.log','native-build.log']: shutil.copy2(W/name,O/name)
shutil.copy2(W/'tone-output/tone-report.json',O/'tone-report.json')
shutil.copy2(R/'mobile_android/app/src/test/snapshots/images/studio.sonylut.android_ToneScreenshotTest_toneControls.png',O/'tone-controls.png')
for name in ['LibRaw-0.21.4-source.tar.gz','libjpeg-turbo-3.0.4-source.tar.gz']: shutil.copy2(R/'dist/android-0.3.3'/name,O/name)
shutil.copytree(R/'mobile_android/app/src/main/assets/licenses',O/'licenses',dirs_exist_ok=True)
(O/'signature-verification.txt').write_text(signature,encoding='utf-8')
(O/'apk-badging.txt').write_text(badging,encoding='utf-8')
(O/'native-tests.txt').write_text(ctest.stdout,encoding='utf-8')
report={'version':'0.3.4','apk_sha256':hashlib.sha256(apk.read_bytes()).hexdigest(),
        'same_certificate_as_0_3_3':True,'jvm_tests':tests,'neutral_byte_identical_to_0_3_2':True,
        'icon_resources':len(icons),'hardware':'UNVERIFIED_ON_HARDWARE'}
(O/'verification.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
print(json.dumps({'tests':sum(t['tests'] for t in tests),'sha256':report['apk_sha256'],'output':str(O)}))
