"""Host native export-quality regression using a read-only JPEG input."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess

import numpy as np
from PIL import Image, JpegImagePlugin

ROOT = Path(__file__).resolve().parents[1]


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("photo", type=Path)
    parser.add_argument("out", type=Path)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    original_hash = digest(args.photo)
    probe = ROOT / ".work/android-m1-ninja/image_probe.exe"
    common = [str(probe), str(args.photo.resolve()), str(ROOT / "shared/test_vectors/identity_17.cube")]
    profile = ROOT / "mobile_android/app/src/main/assets/srgb.icc"
    with Image.open(args.photo) as photo:
        dimensions = photo.size
        reference = np.asarray(photo.convert("RGB"), dtype=np.float32)
    results = []
    for quality in [95, 98, 100]:
        output = args.out / f"quality-{quality}.jpg"
        subprocess.run([*common, str(output.resolve()), str(profile), "0", "1", "0", str(quality)], check=True, capture_output=True)
        with Image.open(output) as image:
            assert image.size == dimensions
            assert JpegImagePlugin.get_sampling(image) == 0
            assert image.info["icc_profile"] == profile.read_bytes()
            # Match the quality's actual quantization tables, rather than trusting a UI label.
            from io import BytesIO
            buffer = BytesIO()
            Image.new("RGB", (8, 8)).save(buffer, "JPEG", quality=quality, subsampling=0)
            with Image.open(BytesIO(buffer.getvalue())) as expected:
                assert image.quantization == expected.quantization
            actual = np.asarray(image.convert("RGB"), dtype=np.float32)
            mse = float(np.mean((actual - reference) ** 2))
            results.append({"quality": quality, "bytes": output.stat().st_size,
                            "dimensions": list(dimensions), "psnr_db": float(10 * np.log10(255 ** 2 / mse)) if mse else None})
    default = args.out / "default-quality.jpg"
    subprocess.run([*common, str(default.resolve()), str(profile)], check=True, capture_output=True)
    assert digest(default) == digest(args.out / "quality-95.jpg")
    for quality in [0, 101]:
        destination = args.out / f"invalid-{quality}.jpg"
        result = subprocess.run([*common, str(destination.resolve()), str(profile), "0", "1", "0", str(quality)], capture_output=True, text=True)
        assert result.returncode != 0 and "Invalid JPEG quality" in result.stderr
        assert not destination.exists()
    assert digest(args.photo) == original_hash
    report = {"platform": "Windows Native; Android JNI execution not tested", "source_sha256": original_hash,
              "quality_cases": results, "default_identical_to_95": True, "invalid_quality_cases": 2,
              "source_unchanged": True}
    (args.out / "quality-report.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(json.dumps(report))


if __name__ == "__main__":
    main()
