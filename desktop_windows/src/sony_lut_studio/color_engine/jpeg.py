"""Windows full-resolution JPEG renderer and local ARW inbox."""
import argparse
from contextlib import contextmanager
import ctypes
from ctypes import wintypes
import os
from pathlib import Path
import sys
import tempfile
import time

import numpy as np
from PIL import Image, ImageCms

from .cube import Cube
from .spaces import SPACES, linear_xyz16, target_srgb


@contextmanager
def completed_input(path):
    # Reject active writers and prevent modification during both decode and EXIF read.
    if os.name != "nt":
        with path.open("rb"):
            yield
        return
    kernel = ctypes.WinDLL("kernel32", use_last_error=True)
    open_file = kernel.CreateFileW
    open_file.argtypes = (wintypes.LPCWSTR, wintypes.DWORD, wintypes.DWORD,
                          wintypes.LPVOID, wintypes.DWORD, wintypes.DWORD, wintypes.HANDLE)
    open_file.restype = wintypes.HANDLE
    handle = open_file(str(path), 0x80000000, 1, None, 3, 0, None)
    if handle == wintypes.HANDLE(-1).value:
        raise ctypes.WinError(ctypes.get_last_error())
    try:
        yield
    finally:
        kernel.CloseHandle(wintypes.HANDLE(handle))


def jpeg_exif(path, width, height):
    metadata = Image.Exif()
    with path.open("rb") as stream:
        original = Image.Exif()
        original.load_from_fp(stream)
        for tag in (271, 272, 306, 315, 33432):
            if tag in original:
                metadata[tag] = original[tag]
        details = original.get_ifd(34665)
        tags = (33434, 33437, 34855, 34864, 34865, 34866, 34867, 36867,
                36868, 36881, 37380, 37383, 37385, 37386, 42035, 42036)
        capture = {tag: details[tag] for tag in tags if tag in details}
    metadata[274] = 1  # LibRaw postprocess applies camera orientation.
    metadata[34665] = {**capture, 40961: 1, 40962: width, 40963: height}
    return metadata


def pixels(xyz16, cube, source, output, ev):
    linear = xyz16.astype(np.float64) * (2.0 ** ev / 65535)
    return np.rint(target_srgb(linear, cube, source, output) * 255).astype(np.uint8)


def render(path, destination, cube, source, output, ev=0):
    if source not in SPACES or output not in SPACES or not np.isfinite(ev) or abs(ev) > 16:
        raise ValueError("Specify valid LUT spaces and a finite exposure within +/-16 EV")
    if path.suffix.lower() != ".arw" or destination.suffix.lower() not in {".jpg", ".jpeg"}:
        raise ValueError("Expected ARW input and JPEG output")
    if destination.exists():
        raise FileExistsError(destination)
    with completed_input(path):
        xyz = linear_xyz16(path)
        height, width = xyz.shape[:2]
        metadata = jpeg_exif(path, width, height)
        rgb = np.empty((height, width, 3), dtype=np.uint8)
        for row in range(0, height, 48):
            band = slice(row, row + 48)
            rgb[band] = pixels(xyz[band], cube, source, output, ev)
    del xyz
    destination.parent.mkdir(parents=True, exist_ok=True)
    profile = ImageCms.ImageCmsProfile(ImageCms.createProfile("sRGB")).tobytes()
    with tempfile.NamedTemporaryFile(dir=destination.parent, delete=False) as tmp:
        staging = Path(tmp.name)
    try:
        Image.fromarray(rgb).save(staging, "JPEG", quality=95, subsampling=0,
                                  exif=metadata, icc_profile=profile)
        if os.name == "nt":
            staging.rename(destination)  # Windows rename fails if target exists.
        else:
            os.link(staging, destination)
    finally:
        staging.unlink(missing_ok=True)


def scan(folder, out, previous, process):
    current = {}
    for path in sorted(folder.iterdir()):
        if path.suffix.lower() != ".arw" or not path.is_file():
            continue
        try:
            stat = path.stat()
            signature = (stat.st_size, stat.st_mtime_ns)
            current[path] = signature
            target = out / (path.stem + ".jpg")
            if signature == previous.get(path) and not target.exists():
                process(path, target)
        except Exception as error:
            print(f"{path}: {error}", file=sys.stderr, flush=True)
    return current


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--lut", type=Path, required=True)
    parser.add_argument("--input-space", choices=SPACES, required=True)
    parser.add_argument("--output-space", choices=SPACES, required=True)
    parser.add_argument("--ev", type=float, default=0)
    parser.add_argument("--watch", action="store_true")
    args = parser.parse_args(argv)
    if not np.isfinite(args.ev) or abs(args.ev) > 16:
        parser.error("Exposure must be within +/-16 EV")
    cube = Cube.read(args.lut)

    def process(path, target):
        render(path, target, cube, args.input_space, args.output_space, args.ev)
        print(target, flush=True)

    if args.watch:
        if not args.input.is_dir():
            parser.error("--watch requires an input directory")
        previous = {}
        try:
            while True:
                previous = scan(args.input, args.output, previous, process)
                time.sleep(2)
        except KeyboardInterrupt:
            return
    else:
        process(args.input, args.output)


if __name__ == "__main__":
    main()
