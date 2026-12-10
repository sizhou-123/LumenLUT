"""Reproducible two-LUT synthetic acceptance run, including same-LUT cold controls."""

import argparse
import itertools
import json
from pathlib import Path
from uuid import uuid4

import numpy as np

from sony_lut_studio.optimizer.cli import main
from sony_lut_studio.camera.control import persist


ROOT = Path(__file__).resolve().parents[2]


def make_lut(path, saturation):
    with path.open("x", encoding="ascii") as f:
        f.write("LUT_3D_SIZE 9\n")
        for b, g, r in itertools.product(np.linspace(0, 1, 9), repeat=3):
            rgb = np.array([r, g, b])
            gray = rgb @ [0.2126, 0.7152, 0.0722]
            f.write(
                " ".join(f"{v:.7f}" for v in gray + saturation * (rgb - gray)) + "\n"
            )


def benchmark(folder):
    folder.mkdir(parents=True, exist_ok=False)
    luts = [folder / "muted.cube", folder / "soft.cube"]
    for lut, sat in zip(luts, (0.26, 0.63)):
        make_lut(lut, sat)
    reports = []
    summary = []
    for mode in ("PP", "CREATIVE_LOOK"):
        cfg = json.loads(
            (ROOT / "docs/phase3-mock-pp.json").read_text(encoding="utf-8")
        )
        cfg["mode"] = mode
        if mode == "CREATIVE_LOOK":
            cfg["domains"] = {"look.Saturation": list(range(-8, 9))}
        config = folder / (mode + ".json")
        persist(config, cfg)
        for name, lut, db in (
            ("first", luts[0], "history"),
            ("warm", luts[1], "history"),
            ("cold", luts[1], "control"),
        ):
            out = folder / (mode + "-" + name)
            main(
                [
                    "fit",
                    "--device",
                    "mock",
                    "--config",
                    str(config),
                    "--lut",
                    str(lut),
                    "--out",
                    str(out),
                    "--db",
                    str(folder / (db + ".sqlite")),
                    "--shared",
                    str(ROOT / "shared"),
                ]
            )
            file = out / "report.json"
            r = json.loads(file.read_text(encoding="utf-8"))
            if name != "cold":
                reports.append(str(file))
            summary.append(
                dict(
                    mode=mode,
                    run=name,
                    search=r["search_frames"],
                    total=r["total_frames"],
                    previous=r["previous_samples"],
                    first=r["history"][0]["metrics"]["delta_e00_mean"],
                    best=r["best"]["metrics"]["delta_e00_mean"],
                    validation=r["validation"]["metrics"]["delta_e00_mean"],
                )
            )
    main(["compare", "--out", str(folder / "comparison.json"), *reports])
    persist(folder / "summary.json", summary)
    return summary


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "directory",
        nargs="?",
        type=Path,
        default=ROOT / "dist" / ("phase3-" + uuid4().hex[:8]),
    )
    print(benchmark(parser.parse_args().directory))
