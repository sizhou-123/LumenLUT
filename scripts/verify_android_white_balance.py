from pathlib import Path
import subprocess,json,numpy as np,rawpy
from colour.temperature import CCT_to_xy_Kang2002
ROOT=Path(__file__).resolve().parents[1]
source=ROOT/".work/usb-frame-20261125T145604761565Z/DSC01921.ARW"
out=ROOT/".work/android-m2-tests/manual-xyz.bin"
out.parent.mkdir(parents=True,exist_ok=True)
subprocess.run([str(ROOT/".work/android-m1-ninja/raw_probe.exe"),str(source),str(out),"5500"],check=True)
x,y=CCT_to_xy_Kang2002(5500)
white=np.array([x/y,1,(1-x-y)/y])
with rawpy.imread(str(source)) as raw:
    gains=1/(raw.rgb_xyz_matrix[:3] @ white)
    reference=raw.postprocess(demosaic_algorithm=rawpy.DemosaicAlgorithm.AHD,output_color=rawpy.ColorSpace.XYZ,output_bps=16,gamma=(1,1),use_camera_wb=False,use_auto_wb=False,user_wb=[*gains,gains[1]],no_auto_bright=True,adjust_maximum_thr=0)
actual=np.memmap(out,dtype=np.uint16,mode="r",shape=reference.shape)
error=max(int(np.abs(reference[row:row+48].astype(np.int32)-actual[row:row+48]).max()) for row in range(0,len(reference),48))
report=dict(temperature=5500,max_uint16_error=error,gains=gains.tolist())
(out.parent/"white-balance.json").write_text(json.dumps(report,indent=2))
assert error<=1,report
print(report)
