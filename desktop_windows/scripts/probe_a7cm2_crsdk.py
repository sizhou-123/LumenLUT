"""USB-only hardware probe. Default operation only enumerates and reads properties."""

import argparse
import json
from pathlib import Path
import sys

from sony_lut_studio.camera.control import persist
from sony_lut_studio.camera.windows import CrSdkA7C2Camera

ROOT = Path(__file__).resolve().parents[2]


def save_probe(camera, output):
    state = camera.observe()
    matrix = camera.capability()
    if camera.context(camera.observe()) != camera.context(state):
        raise RuntimeError("Camera context changed during probe")
    output.parent.mkdir(parents=True, exist_ok=True)
    persist(output.with_suffix(".observations.json"), state)
    persist(output, matrix)


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--bridge-dir", type=Path, default=ROOT / "dist/bridge-sdk")
    p.add_argument(
        "--sdk-dir",
        type=Path,
        required=True,
        help="External directory containing Cr_Core.dll",
    )
    p.add_argument("--output", type=Path, default=Path("a7cm2_capability_matrix.json"))
    p.add_argument("--backups", type=Path, default=ROOT / ".work/camera-backups")
    action = p.add_mutually_exclusive_group()
    action.add_argument(
        "--trial",
        nargs=2,
        action="append",
        metavar=("PROPERTY", "VALUE"),
        help="Try one advertised SDK value, read back and restore",
    )
    action.add_argument("--restore", type=Path)
    action.add_argument(
        "--capture", type=Path, help="New folder for one RAW+JPEG capture"
    )
    args = p.parse_args(argv)
    try:
        with CrSdkA7C2Camera(
            ROOT / "shared", args.backups, args.bridge_dir, args.sdk_dir
        ) as camera:
            if args.restore:
                camera.restore(args.restore)
            manual_required = False
            for key, value in args.trial or []:
                try:
                    result = camera.apply({key: int(value, 0)}, trial=True)
                except RuntimeError:
                    if camera.mismatched:
                        save_probe(camera, args.output)
                    raise
                manual_required |= not bool(result["backup"])
                print(json.dumps(result, ensure_ascii=False))
            if args.capture:
                print(json.dumps(camera.capture(args.capture), ensure_ascii=False))
            save_probe(camera, args.output)
            print(args.output.resolve())
            if manual_required:
                return 2
    except (ValueError, ImportError, RuntimeError, OSError) as exc:
        print(f"Probe stopped: {exc}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
