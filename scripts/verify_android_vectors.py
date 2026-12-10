"""Compare the host C++ pipeline against the unchanged Windows Python engine."""
import argparse
import json
import subprocess
from pathlib import Path
import numpy as np
from sony_lut_studio.color_engine.cube import Cube
from sony_lut_studio.color_engine.spaces import encode, target_srgb

ROOT = Path(__file__).resolve().parents[1]
SPACES = ["sRGB", "S-Log3/S-Gamut3.Cine", "Rec.709/Gamma2.4"]

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("probe", type=Path)
    parser.add_argument("report", type=Path)
    parser.add_argument("--cube", default="nonlinear_m1.cube")
    args = parser.parse_args()
    path = ROOT / "shared/test_vectors" / args.cube
    cube = Cube.read(path)
    rng = np.random.default_rng(20261126)
    xyz = np.concatenate([np.zeros((1,3)), [[.1710846,.18,.1959894]], rng.uniform(-.01,1.2,(128,3))])
    cases = []
    for source in (0,1):
        for output in (0,2):
            for strength in (0,.5,1):
                for ev in (-1,0,1):
                    exposed = xyz * 2.0 ** ev
                    base = np.clip(encode(exposed,"sRGB"),0,1)
                    look = target_srgb(exposed,cube,SPACES[source],SPACES[output])
                    expected = (1-strength)*base+strength*look
                    for pixel,result in zip(xyz,expected):
                        cases.append(dict(xyz=pixel.tolist(),source=source,output=output,strength=strength,ev=ev,expected=result.tolist()))
    request = "".join(" ".join(map(str,[*c["xyz"],c["source"],c["output"],c["strength"],c["ev"]]))+"\n" for c in cases)
    response = subprocess.run([str(args.probe.resolve()),str(path)],input=request,text=True,capture_output=True,check=True)
    actual = np.loadtxt(response.stdout.splitlines())
    error = float(np.max(np.abs(actual-np.array([c["expected"] for c in cases]))))
    assert error < 1e-4, error
    args.report.parent.mkdir(parents=True,exist_ok=True)
    args.report.write_text(json.dumps(dict(cases=len(cases),max_absolute_error=error,tolerance=1e-4,encoding="float64 before JPEG"),indent=2))
    print(f"{len(cases)} float pixel cases passed, maximum error {error:.9g}")

if __name__ == "__main__":
    main()
