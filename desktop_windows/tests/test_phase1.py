import itertools
import json
from pathlib import Path

import numpy as np
import pytest
from PIL import Image

from sony_lut_studio.color_engine.cube import Cube
from sony_lut_studio.color_engine.analysis import analyze
from sony_lut_studio.color_engine.cli import export
from sony_lut_studio.color_engine.spaces import (
    SPACES,
    matrix,
    decode,
    encode,
    lab,
    delta_E_CIE2000,
    loss,
    render_arw,
    target_srgb,
)
from sony_lut_studio.contracts import Contracts

ROOT = Path(__file__).resolve().parents[2]
SHARED = ROOT / "shared"
V = SHARED / "test_vectors"
GOLD = json.loads((V / "color.v1.json").read_text())
IDENTITY = V / "identity_17.cube"


def test_published_color_answers():
    for case in GOLD["xyz_to_lab"]:
        np.testing.assert_allclose(lab(case["xyz"]), case["expected_lab"], atol=1e-8)
    rows = GOLD["delta_e00"]
    result = delta_E_CIE2000(
        [r["reference_lab"] for r in rows], [r["sample_lab"] for r in rows]
    )
    assert np.max(np.abs(result - [r["expected"] for r in rows])) < 1e-4


@pytest.mark.parametrize("space", SPACES)
def test_color_roundtrip(space):
    xyz = decode(np.array([[0.2, 0.4, 0.7], [0.5, 0.5, 0.5]]), "sRGB")
    np.testing.assert_allclose(decode(encode(xyz, space), space), xyz, atol=1e-7)


def test_slog_anchor():
    xyz = [0.18, 0.18, 0.18] @ matrix("S-Log3/S-Gamut3.Cine").T
    np.testing.assert_allclose(
        encode(xyz, "S-Log3/S-Gamut3.Cine"), 420 / 1023, atol=1e-8
    )


@pytest.mark.parametrize("method", ["tetrahedral", "trilinear"])
def test_shared_lut(method):
    cube = Cube.read(IDENTITY)
    for c in GOLD["identity_lut"]["cases"]:
        np.testing.assert_allclose(
            cube.apply(c["rgb"], method), c["expected_rgb"], atol=1e-9
        )


def test_nonlinear_cell_all_six_tetrahedra():
    table = np.zeros((2, 2, 2, 3))
    table[1, 1, 1] = 1
    cube = Cube(table, np.zeros(3), np.ones(3))
    for rgb in itertools.permutations([0.1, 0.35, 0.8]):
        np.testing.assert_allclose(cube.apply(rgb), min(rgb))
        np.testing.assert_allclose(cube.apply(rgb, "trilinear"), np.prod(rgb))


def test_1d_and_domain(tmp_path):
    path = tmp_path / "1.cube"
    path.write_text(
        "# one\nLUT_1D_SIZE 2\nDOMAIN_MIN -1 0 1\nDOMAIN_MAX 1 2 3\n0 1 -2\n1 0 4\n"
    )
    cube = Cube.read(path)
    np.testing.assert_allclose(cube.apply([0, 5, 0]), [0.5, 0, -2])


@pytest.mark.parametrize(
    "content",
    [
        "LUT_1D_SIZE 2\n0 0 0",
        "LUT_1D_SIZE 2\nDOMAIN_MIN 0 0 1\n0 0 0\n1 1 1",
        "LUT_1D_SIZE 2\n0 nan 0\n1 1 1",
        "LUT_3D_SIZE 2\nLUT_1D_SIZE 2\n0 0 0",
        "LUT_1D_SIZE 2\nLUT_1D_SIZE 2",
        "LUT_1D_SIZE 2\nDOMAIN_MAX inf 1 1\n0 0 0\n1 1 1",
    ],
)
def test_bad_cube(tmp_path, content):
    path = tmp_path / "bad.cube"
    path.write_text(content)
    with pytest.raises(ValueError):
        Cube.read(path)


def test_weighted_loss():
    a = np.array([[50.0, 0, 0], [20, 10, 10]])
    b = a + [[1, 1, 0], [3, 0, -1]]
    d = delta_E_CIE2000(a, b)
    expected = (
        d.mean()
        + 0.5 * np.percentile(d, 95)
        + 1.8 * d[0]
        + 1.2 * d[1]
        + 0.6 * np.sqrt(5)
    )
    assert loss(a, b, [True, False], [False, True]) == pytest.approx(expected)
    with pytest.raises(ValueError):
        loss(a, b, [True])
    assert loss(a, a) == 0


def test_expressibility_and_recipes(tmp_path):
    dst = tmp_path / "results"
    report = export(IDENTITY, "sRGB", "sRGB", SHARED, dst)
    for mode, model in report["models"].items():
        assert model["grade"] == "A"
        assert (
            model["residual_hue_rms_deg"] < 1e-8
            and model["residual_split_tone_ab"] < 1e-8
        )
        assert model["model_p95_de00"] < 1e-8
        doc = json.loads((dst / f"recipe_{mode}.json").read_text(encoding="utf-8"))
        Contracts(SHARED).validate("recipe", doc)
        assert doc["calibration"] == {"mode": "NONE", "origin": "OFFLINE"}
    with pytest.raises(FileExistsError):
        export(IDENTITY, "sRGB", "sRGB", SHARED, dst)
    cube = Cube.read(IDENTITY)
    cube.table = cube.table[..., [1, 2, 0]]
    warped = analyze(cube, "sRGB", "sRGB")
    assert all(m["grade"] == "D" for m in warped["models"].values())
    assert abs(warped["global_hue_shift_deg"]) > 45
    cube = Cube.read(IDENTITY)
    cube.table[..., 2] += 0.4 * (cube.table[..., 0] - 0.5)
    assert analyze(cube, "sRGB", "sRGB")["split_tone_ab_distance"] > 5


def test_raw_pipeline_tiles(monkeypatch, tmp_path):
    import rawpy

    class SyntheticRaw:
        def __enter__(self):
            return self

        def __exit__(self, *exc):
            pass

        def postprocess(self, **kw):
            assert kw["output_color"] == rawpy.ColorSpace.XYZ
            assert (
                kw["gamma"] == (1, 1) and kw["no_auto_bright"] and kw["use_camera_wb"]
            )
            return np.full((50, 4, 3), 8192, dtype=np.uint16)

    monkeypatch.setattr(rawpy, "imread", lambda _: SyntheticRaw())
    cube = Cube.read(IDENTITY)
    info = render_arw(
        "synthetic", cube, "Rec.709", "Rec.709", tmp_path, gray_roi=(0, 0, 2, 2)
    )
    assert info["linear_xyz_scale"] == pytest.approx(0.18 / 8192)
    target = target_srgb(np.full(3, 0.18), cube, "sRGB", "sRGB")
    np.testing.assert_allclose(
        np.load(tmp_path / "target_lab.npy")[-1, 0],
        lab(decode(target, "sRGB")),
        atol=1e-4,
    )
    np.testing.assert_array_equal(
        np.asarray(Image.open(tmp_path / "target_srgb.png"))[0, 0],
        np.rint(255 * target),
    )
    with pytest.raises(ValueError):
        render_arw("synthetic", cube, "sRGB", "sRGB", tmp_path, gray_roi=(0, 0, 10, 10))


@pytest.mark.parametrize("size", [17, 33, 65])
def test_standard_cube_sizes(tmp_path, size):
    x = np.linspace(0, 1, size)
    b, g, r = np.meshgrid(x, x, x, indexing="ij")
    path = tmp_path / f"{size}.cube"
    np.savetxt(
        path,
        np.stack([r, g, b], axis=-1).reshape(-1, 3),
        header=f"LUT_3D_SIZE {size}",
        comments="",
        fmt="%.8f",
    )
    if size == 33:
        result = export(path, "sRGB", "sRGB", SHARED, tmp_path / "benchmark")
        assert result["lut_analysis_seconds"] < 3
    else:
        np.testing.assert_allclose(
            Cube.read(path).apply([0.12, 0.44, 0.71]), [0.12, 0.44, 0.71]
        )


def test_paired_jpeg_regions(tmp_path):
    from sony_lut_studio.color_engine.comparison import compare_regions

    exif = Image.Exif()
    exif[0xA001] = 1
    jpeg = tmp_path / "frame.jpg"
    image = Image.new("RGB", (8, 8), (128, 128, 128))
    image.save(jpeg, exif=exif)
    target = tmp_path / "target.npy"
    np.save(target, lab(decode(np.full((8, 8, 3), 128 / 255), "sRGB")))
    pair = {"target": [0, 0, 4, 4], "jpeg": [1, 1, 4, 4], "class": "NEUTRAL"}
    assert compare_regions(target, jpeg, [pair])["weighted_loss"] < 1e-8
    with pytest.raises(ValueError, match="ROI outside"):
        compare_regions(target, jpeg, [{**pair, "target": [0, 0, 20, 20]}])
    image.save(jpeg)
    with pytest.raises(ValueError, match="sRGB"):
        compare_regions(target, jpeg, [pair])
