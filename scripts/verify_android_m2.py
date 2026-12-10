"""Host-native M2 image tests. Android storage tests are separate."""
from pathlib import Path
import subprocess,hashlib,json
import numpy as np
from PIL import Image,ImageCms
ROOT=Path(__file__).resolve().parents[1]
out=ROOT/".work/android-m2-tests"
out.mkdir(parents=True,exist_ok=True)
probe=ROOT/".work/android-m1-ninja/image_probe.exe"
cube=ROOT/"shared/test_vectors/identity_17.cube"
profile=ROOT/"mobile_android/app/src/main/assets/srgb.icc"
source=ROOT/".work/usb-frame-20261125T145604761565Z/DSC01921.ARW"
def render(source,destination,edge=0,orientation=1,temperature=0):
 subprocess.run([str(probe),str(source),str(cube),str(destination),str(profile),str(edge),str(orientation),str(temperature)],check=True,capture_output=True)
def digest(p):
 with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
before=digest(source)
full=out/"real-full.jpg"
render(source,full)
with Image.open(full) as im:
 assert im.size==(7040,4688)
 exif=im.getexif();assert exif[274]==1 and exif[272]=="ILCE-7CM2"
 original=Image.Exif()
 with source.open("rb") as stream:
  original.load_from_fp(stream)
  assert exif.get_ifd(34665)[36867]==original.get_ifd(34665)[36867]
 assert im.info["icc_profile"]==profile.read_bytes()
 assert ImageCms.getProfileName(ImageCms.ImageCmsProfile(__import__('io').BytesIO(im.info["icc_profile"]))).strip()=="sRGB built-in"
assert digest(source)==before
pixels=np.zeros((24,32,3),dtype=np.uint8)
pixels[:12,:16]=[180,40,20];pixels[:12,16:]=[20,180,40];pixels[12:,:16]=[40,20,180];pixels[12:,16:]=[160,160,160]
photo=out/"orientation-source.jpg"
Image.fromarray(pixels).save(photo,quality=98,subsampling=0)
with Image.open(photo) as im: reference=im.copy()
operations=[None,Image.Transpose.FLIP_LEFT_RIGHT,Image.Transpose.ROTATE_180,Image.Transpose.FLIP_TOP_BOTTOM,Image.Transpose.TRANSPOSE,Image.Transpose.ROTATE_270,Image.Transpose.TRANSVERSE,Image.Transpose.ROTATE_90]
errors=[]
for orientation,operation in enumerate(operations,1):
 target=out/f"orientation-{orientation}.jpg";render(photo,target,orientation=orientation)
 expected=reference if operation is None else reference.transpose(operation)
 with Image.open(target) as im:
  assert im.size==expected.size
  error=int(np.abs(np.array(im).astype(int)-np.array(expected).astype(int)).max())
  assert error<=8,(orientation,error)
  errors.append(error)
preview=out/"preview.jpg";render(photo,preview,edge=16)
with Image.open(preview) as im:
 assert im.size==(16,12)
 expected=np.array(reference)[::2,::2]
 assert np.max(np.abs(np.array(im).astype(int)-expected.astype(int)))<=12
manual=out/"manual-white-balance.jpg";render(source,manual,edge=320,temperature=5500)
with Image.open(manual) as im:assert max(im.size)==320
report=dict(raw_dimensions=[7040,4688],raw_sha256=before,raw_unchanged=True,orientation_cases=8,orientation_max_errors=errors,preview_dimensions=[16,12],manual_white_balance="5500 K native render passed",platform="Windows Native; Android execution not tested")
(out/"report.json").write_text(json.dumps(report,indent=2))
print(json.dumps(report,indent=2))
