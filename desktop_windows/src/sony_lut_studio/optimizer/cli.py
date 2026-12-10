"""Command-line entry for calibration, held-out validation and multi-LUT comparison."""

import argparse
from contextlib import ExitStack
import json
from pathlib import Path

import optuna

from ..camera.control import persist
from ..camera.mock import MockA7C2Camera
from ..camera.windows import CrSdkA7C2Camera
from ..contracts import read_json
from .loop import compare, run, search_space
from .model import SampleStore


def confirm(payload):
    print(json.dumps(payload, ensure_ascii=False, indent=2))
    return input("完成后输入 OK，其他输入停止：").strip() == "OK"


def main(argv=None):
    parser = argparse.ArgumentParser()
    sub = parser.add_subparsers(dest="command", required=True)
    fit = sub.add_parser("fit")
    for name in ("config", "lut", "out", "db", "shared"):
        fit.add_argument("--" + name, required=True, type=Path)
    fit.add_argument("--device", choices=("mock", "usb"), required=True)
    fit.add_argument("--bridge", type=Path)
    fit.add_argument("--sdk", type=Path)
    fit.add_argument(
        "--verify-control",
        action="append",
        default=[],
        help="Explicitly trial and restore one named control before this run",
    )
    comparison = sub.add_parser("compare")
    comparison.add_argument("--out", required=True, type=Path)
    comparison.add_argument("reports", nargs="+", type=Path)
    args = parser.parse_args(argv)
    if args.command == "compare":
        if args.out.exists():
            parser.error("Comparison output already exists")
        persist(args.out, compare([read_json(p) for p in args.reports]))
        return 0
    optuna.logging.set_verbosity(optuna.logging.WARNING)
    cfg = read_json(args.config)
    if args.out.exists():
        parser.error("Choose a new output directory for each run")
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.db.parent.mkdir(parents=True, exist_ok=True)
    backups = args.db.parent / "camera-backups"
    with ExitStack() as stack:
        if args.device == "mock":
            cam = MockA7C2Camera(args.shared, backups, cfg["mode"])
            cam.chart_scene = cfg["calibration_mode"] == "COLORCHECKER_24"

            def scene(_):
                cam.validation_scene = True
                return True
        else:
            if not args.bridge or not args.sdk:
                parser.error("USB requires --bridge and --sdk runtime directories")
            cam = stack.enter_context(
                CrSdkA7C2Camera(args.shared, backups, args.bridge, args.sdk)
            )
            from time import monotonic, sleep

            end = monotonic() + 12
            while not cam.observe()["properties"] and monotonic() < end:
                sleep(0.2)
            scene = confirm
        from .capture import lock_state, live

        state, _ = lock_state(cam, cfg)
        space = search_space(state, cfg)
        keys = space if args.device == "mock" else args.verify_control
        for key in keys:
            values = space[key]
            current = live(state, key)
            offered = [v for v in values if v != current]
            if offered:
                other = min(offered, key=lambda v: abs(v - current))
                cam.apply({key: other}, trial=True)
        report = run(
            cam,
            SampleStore(args.db),
            cfg,
            args.lut,
            args.out,
            guide=confirm,
            change_scene=scene,
        )
        print(
            json.dumps(
                {
                    k: report[k]
                    for k in ("origin", "best", "validation", "total_frames")
                },
                ensure_ascii=False,
            )
        )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
