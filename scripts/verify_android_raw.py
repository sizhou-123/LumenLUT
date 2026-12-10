"""Compare native LibRaw XYZ16 with the existing rawpy reference without editing the RAW."""
import argparse
import hashlib
import json
import subprocess
from pathlib import Path
import numpy as np
from sony_lut_studio.color_engine.spaces import linear_xyz16

parser = argparse.ArgumentParser()
parser.add_argument("probe", type=Path)
parser.add_argument("raw", type=Path)
parser.add_argument("output", type=Path)
args = parser.parse_args()
args.output.mkdir(parents=True, exist_ok=True)
def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream,"sha256").hexdigest()
before = digest(args.raw)
binary = args.output / "native-xyz16.bin"
process = subprocess.run([str(args.probe.resolve()),str(args.raw.resolve()),str(binary.resolve())],text=True,capture_output=True,check=True)
width,height,flip,model = process.stdout.strip().split(" ",3)
reference = linear_xyz16(args.raw)
assert reference.shape == (int(height),int(width),3)
assert binary.stat().st_size == reference.nbytes
actual = np.memmap(binary,dtype=np.uint16,mode="r",shape=reference.shape)
maximum = 0
for start in range(0,len(reference),48):
    delta = reference[start:start+48].astype(np.int32)-actual[start:start+48]
    maximum = max(maximum,int(np.abs(delta).max()))
report = dict(model=model,width=int(width),height=int(height),original_flip=int(flip),maximum_uint16_error=maximum,
              source_sha256=before,source_unchanged=before==digest(args.raw),platform="Windows Native vs rawpy")
(args.output / "raw-comparison.json").write_text(json.dumps(report,indent=2))
assert maximum <= 1 and report["source_unchanged"], report
print(json.dumps(report,indent=2))
