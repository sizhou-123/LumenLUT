"""Exercise the actual native JPEG pipeline; never modifies source photographs."""
from pathlib import Path
import hashlib
import json
import subprocess
import sys
import numpy as np
from PIL import Image

root = Path(__file__).resolve().parents[1]
source, out = map(Path, sys.argv[1:3])
out.mkdir(parents=True, exist_ok=True)
digest = lambda p: hashlib.sha256(p.read_bytes()).hexdigest()
before = digest(source)
probe = root / '.work/android-m1-ninja/image_probe.exe'
lut = root / 'shared/test_vectors/identity_17.cube'
profile = root / 'mobile_android/app/src/main/assets/srgb.icc'
def run(name, edge, contrast, saturation):
    path = out / (name + '.jpg')
    subprocess.run([str(probe), str(source), str(lut), str(path), str(profile),
                    str(edge), '1', '0', '95', str(contrast), str(saturation)], check=True, capture_output=True)
    return path
neutral = run('neutral', 0, 1, 1)
mono = run('mono', 0, 1, 0)
vivid = run('vivid', 0, 1.15, 1.2)
preview = run('mono-preview', 1600, 1, 0)
with Image.open(source) as img: dimensions = img.size
for path in [neutral, mono, vivid]:
    with Image.open(path) as img:
        assert img.size == dimensions
        assert img.info['icc_profile'] == profile.read_bytes()
with Image.open(mono) as img:
    pixels = np.asarray(img.convert('RGB'), dtype=np.int16)
    assert np.max(np.ptp(pixels, axis=2)) <= 2
with Image.open(preview) as img:
    assert max(img.size) == 1600
    assert np.max(np.ptp(np.asarray(img.convert('RGB'), dtype=np.int16), axis=2)) <= 2
assert digest(vivid) != digest(neutral)
old = root / 'dist/android-0.3.2'
assert digest(source) == before
report = {'source_unchanged': True, 'dimensions': dimensions, 'full_size_cases': 3,
          'grayscale_full_and_preview': True, 'vivid_changes_pixels': True,
          'icc_preserved': True, 'platform': 'Windows Native, not Android device',
          'neutral_sha256': digest(neutral)}
(out / 'tone-report.json').write_text(json.dumps(report, indent=2), encoding='utf-8')
print(json.dumps(report))
