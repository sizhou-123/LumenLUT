from pathlib import Path

import numpy as np
import pytest
from PIL import Image

from sony_lut_studio.color_engine import jpeg
from sony_lut_studio.color_engine.cube import Cube

ROOT = Path(__file__).resolve().parents[2]
LUT = ROOT / "shared/test_vectors/identity_17.cube"


@pytest.mark.parametrize("source,output,expected", [
    ("sRGB", "sRGB", 118),
    ("S-Log3/S-Gamut3.Cine", "sRGB", 105),
    ("Rec.709/Gamma2.4", "Rec.709/Gamma2.4", 118),
])
def test_before_jpeg(source, output, expected):
    gray = np.rint(np.array([0.95046, 1, 1.08906]) * 0.18 * 65535).astype(np.uint16)
    actual = jpeg.pixels(gray.reshape(1, 1, 3), Cube.read(LUT), source, output, 0)
    assert np.max(np.abs(actual.astype(int) - expected)) <= 1


def test_real_lut_values_applied(tmp_path):
    path = tmp_path / "red.cube"
    path.write_text("LUT_3D_SIZE 2\n" + "1 0 0\n" * 8)
    result = jpeg.pixels(np.zeros((1, 1, 3)), Cube.read(path), "sRGB", "sRGB", 1)
    assert result.tolist() == [[[255, 0, 0]]]


def test_watch_waits_for_stability_and_retries(tmp_path):
    raw = tmp_path / "frame.ARW"
    raw.write_bytes(b"a")
    seen = []

    def receive(path, dest):
        seen.append(path)
        if len(seen) == 1:
            raise OSError("still receiving")
        dest.write_bytes(b"done")

    state = jpeg.scan(tmp_path, tmp_path, {}, receive)
    raw.write_bytes(b"ab")
    state = jpeg.scan(tmp_path, tmp_path, state, receive)
    assert not seen
    for _ in range(3):
        state = jpeg.scan(tmp_path, tmp_path, state, receive)
    assert seen == [raw, raw]


def test_failure_preserves_inputs_and_existing_output(tmp_path):
    raw = tmp_path / "bad.ARW"
    raw.write_bytes(b"truncated")
    target = tmp_path / "bad.jpg"
    with pytest.raises(Exception):
        jpeg.render(raw, target, Cube.read(LUT), "sRGB", "sRGB")
    assert not target.exists()
    target.write_bytes(b"existing")
    with pytest.raises(FileExistsError):
        jpeg.render(raw, target, Cube.read(LUT), "sRGB", "sRGB")
    assert target.read_bytes() == b"existing" and raw.read_bytes() == b"truncated"


def test_cli_requires_both_spaces():
    with pytest.raises(SystemExit):
        jpeg.main(["input.arw", "output.jpg", "--lut", str(LUT), "--input-space", "sRGB"])


def test_synthetic_capture_metadata_and_jpeg(tmp_path, monkeypatch):
    # Tiny TIFF fixture supplies controlled source EXIF; pixels are synthetic.
    raw = tmp_path / "frame.ARW"
    meta = Image.Exif()
    meta[272] = "test model"
    meta[34665] = {36867: "2026:11:25 12:30:00"}
    raw.write_bytes(meta.tobytes()[6:])  # TIFF header and IFDs without the JPEG EXIF prefix.
    monkeypatch.setattr(jpeg, "linear_xyz16", lambda _: np.zeros((51, 8, 3), dtype=np.uint16))
    dest = tmp_path / "out.jpg"
    jpeg.main([str(raw), str(dest), "--lut", str(LUT), "--input-space", "sRGB", "--output-space", "sRGB"])
    with Image.open(dest) as image:
        assert image.size == (8, 51) and image.format == "JPEG"
        assert image.getexif()[272] == "test model"
        assert image.getexif().get_ifd(34665)[36867] == "2026:11:25 12:30:00"
        assert image.getexif()[274] == 1 and image.info["icc_profile"]


@pytest.mark.skipif(jpeg.os.name != "nt", reason="Windows file sharing")
def test_input_with_active_writer_is_deferred(tmp_path):
    raw = tmp_path / "incoming.ARW"
    with raw.open("wb") as writer:
        writer.write(b"pending")
        with pytest.raises(OSError):
            with jpeg.completed_input(raw):
                pytest.fail("Opened an active transfer")
    with jpeg.completed_input(raw):
        assert raw.read_bytes() == b"pending"
