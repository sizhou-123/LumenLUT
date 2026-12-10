"""Compare a finished FTP inbox with the camera originals. Read-only."""
import argparse
import json
from pathlib import Path

from sony_lut_studio.color_engine.jpeg import completed_input
from sony_lut_studio.color_engine.spaces import linear_xyz16
from sony_lut_studio.optimizer.capture import digest


def verify(inbox, originals):
    if not originals or not inbox.is_dir():
        raise ValueError("Supply a receive directory and at least one camera original")
    received = {p.name.casefold(): p for p in inbox.iterdir()
                if p.is_file() and p.suffix.lower() == ".arw"}
    expected = {p.name.casefold() for p in originals}
    if len(expected) != len(originals) or set(received) != expected:
        raise ValueError(f"ARW inventory mismatch: missing={expected-set(received)}, extra={set(received)-expected}")
    records = []
    for source in originals:
        target = received[source.name.casefold()]
        if source.samefile(target):
            raise ValueError("Supply independent originals and received files")
        with completed_input(source), completed_input(target):
            checksum = digest(source)
            if checksum != digest(target):
                raise ValueError(f"Incomplete or different ARW: {target.name}")
            xyz = linear_xyz16(target)
            height, width, channels = xyz.shape
            if channels != 3 or min(height, width) <= 0:
                raise ValueError(f"Invalid decoded image: {target.name}")
            del xyz
            records.append(dict(file=target.name, bytes=target.stat().st_size,
                                sha256=checksum, width=width, height=height))
    return records


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inbox", type=Path)
    parser.add_argument("originals", type=Path, nargs="+")
    args = parser.parse_args()
    print(json.dumps(verify(args.inbox, args.originals), indent=2))
