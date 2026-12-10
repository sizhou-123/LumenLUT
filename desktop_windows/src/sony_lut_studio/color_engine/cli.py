"""Analyze one LUT and export two independent offline recipe candidates."""

import argparse
from datetime import datetime, timezone
from hashlib import sha256
import json
from pathlib import Path
from tempfile import TemporaryDirectory
from time import perf_counter
from uuid import uuid4

from ..contracts import Contracts
from .cube import Cube
from .spaces import SPACES, render_arw
from .analysis import analyze, settings_for


def write_json(path, value):
    path.write_text(
        json.dumps(value, ensure_ascii=False, indent=2, allow_nan=False),
        encoding="utf-8",
    )


def export(
    lut,
    source,
    output,
    shared,
    destination,
    raw=None,
    ev=0,
    gray_roi=None,
    jpeg=None,
    rois=None,
):
    if (jpeg is None) != (rois is None) or (jpeg and not raw):
        raise ValueError("Paired comparison requires --arw, --jpeg and --rois")
    if jpeg and raw.stem.casefold() != jpeg.stem.casefold():
        raise ValueError("Expected matching original RAW and JPEG frame names")
    start = perf_counter()
    if destination.exists():
        raise FileExistsError(f"Output already exists: {destination}")
    destination.parent.mkdir(parents=True, exist_ok=True)
    cube = Cube.read(lut)
    report = analyze(cube, source, output)
    metadata = {
        "name": lut.name,
        "sha256": sha256(lut.read_bytes()).hexdigest(),
        "input_space": source,
        "output_space": output,
    }
    report["source_lut"] = metadata
    contracts = Contracts(shared)
    with TemporaryDirectory(dir=destination.parent) as staging:
        folder = Path(staging) / "result"
        folder.mkdir()
        for mode, model in report["models"].items():
            recipe = {
                "schema_version": 1,
                "camera_model": "ILCE-7CM2",
                "recipe_id": str(uuid4()),
                "name": f"{lut.stem} · {mode}",
                "created_at": datetime.now(timezone.utc).isoformat(),
                "source_lut": metadata,
                "lighting_tags": [],
                "calibration": {"mode": "NONE", "origin": "OFFLINE"},
                "settings": settings_for(mode, model["controls"]),
            }
            contracts.validate("recipe", recipe)
            write_json(folder / f"recipe_{mode}.json", recipe)
        report["lut_analysis_seconds"] = perf_counter() - start
        if raw:
            report["raw_render"] = render_arw(
                raw, cube, source, output, folder, ev, gray_roi
            )
        if jpeg:
            from .comparison import compare_regions

            report["jpeg_comparison"] = compare_regions(
                folder / "target_lab.npy",
                jpeg,
                json.loads(rois.read_text(encoding="utf-8")),
            )
        write_json(folder / "report.json", report)
        folder.rename(destination)
    return report


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("lut", type=Path)
    parser.add_argument("--input-space", choices=SPACES, required=True)
    parser.add_argument("--output-space", choices=("sRGB", "Rec.709"), default="sRGB")
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--shared", type=Path, default=Path("shared"))
    parser.add_argument("--arw", type=Path)
    parser.add_argument("--jpeg", type=Path)
    parser.add_argument("--rois", type=Path)
    parser.add_argument("--ev", type=float, default=0.0)
    parser.add_argument(
        "--gray-roi", type=int, nargs=4, metavar=("X", "Y", "WIDTH", "HEIGHT")
    )
    args = parser.parse_args(argv)
    if not args.arw and (args.ev or args.gray_roi):
        parser.error("--ev and --gray-roi require --arw")
    try:
        report = export(
            args.lut,
            args.input_space,
            args.output_space,
            args.shared,
            args.out,
            args.arw,
            args.ev,
            args.gray_roi,
            args.jpeg,
            args.rois,
        )
    except (ValueError, OSError) as error:
        parser.exit(1, str(error) + "\n")
    print(
        f"{args.out} / {report['recommended_mode']} / {report['lut_analysis_seconds']:.3f} s"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
