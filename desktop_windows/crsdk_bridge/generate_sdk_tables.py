"""Compile names against the user's own official headers. Never assign property codes."""

import json
import re
import sys
from pathlib import Path


def generate(headers, output):
    source = (headers / "CrDeviceProperty.h").read_text(
        encoding="utf-8-sig", errors="replace"
    )
    names = set(re.findall(r"\bCr\w+", source))
    catalog = json.loads(
        (
            Path(__file__).resolve().parents[1]
            / "src/sony_lut_studio/camera/catalog.json"
        ).read_text()
    )
    rows = [
        f'{{SCRSDK::{symbol}, "{key}"}},'
        for key, symbol in catalog.items()
        if symbol in names
    ]
    if not rows:
        raise ValueError("No supported property definitions found in Sony headers")
    (output / "catalog.inc").write_text("\n".join(rows))
    cb = (headers / "IDeviceCallback.h").read_text(encoding="utf-8-sig")
    cb = re.sub(r"/\*.*?\*/|//[^\n]*", "", cb, flags=re.S)
    overrides = []
    seen = set()
    for name, args in re.findall(r"virtual\s+void\s+(On\w+)\s*\(([^)]*)\)", cb):
        args = re.sub(r"\s*=\s*[^,]+", "", args)
        body = ""
        if name == "OnConnected":
            body = "signal(1);"
        elif name in ("OnWarning", "OnDisconnected", "OnError"):
            variable = re.search(r"(\w+)\s*$", args.split(",")[0]).group(1)
            body = f'event("{name}", {variable});'

        elif name == "OnCompleteDownload":
            first = args.split(",")[0]
            variable = re.search(r"(\w+)\s*$", first).group(1)
            body = f"downloaded({variable});"
        overrides.append(f"void {name}({args}) override {{ {body} }}")
        seen.add(name)
    if not {"OnConnected", "OnDisconnected", "OnError", "OnCompleteDownload"} <= seen:
        raise ValueError(
            "Unsupported SDK callback header; inspect this version before building"
        )
    (output / "callbacks.inc").write_text("\n".join(overrides))


if __name__ == "__main__":
    generate(*map(Path, sys.argv[1:]))

