import importlib.util
import json
from pathlib import Path
import sqlite3

import numpy as np
from PIL import Image
import pytest

from sony_lut_studio.calibration.sampling import chart_corners, measure, warp
from sony_lut_studio.camera.control import SafetyError
from sony_lut_studio.camera.mock import MockA7C2Camera
from sony_lut_studio.color_engine.comparison import jpeg_primary
from sony_lut_studio.contracts import Contracts, read_json
from sony_lut_studio.optimizer.capture import capture_at, lock_state
from sony_lut_studio.optimizer.loop import (
    acquisition,
    candidates,
    compare,
    run,
    search_space,
)
from sony_lut_studio.optimizer.model import SampleStore, predict, train

ROOT = Path(__file__).resolve().parents[2]
SHARED = ROOT / "shared"
CFG = ROOT / "docs/phase3-mock-pp.json"


def test_chart_detect_both_orientations_and_manual_perspective():
    rng = np.random.default_rng(14)
    colors = rng.uniform(0.12, 0.84, (24, 3))
    colors[-6:] = np.linspace(0.91, 0.17, 6)[:, None]
    frame = np.zeros((110, 150, 3))
    for i, color in enumerate(colors):
        y, x = divmod(i, 6)
        frame[15 + y * 20 : 30 + y * 20, 15 + x * 20 : 30 + x * 20] = color
    result, _ = measure(frame, frame[::-1, ::-1], frame, "COLORCHECKER_24", {})
    assert result["metrics"]["delta_e00_mean"] < 1e-8
    assert result["classes"].count("SKIN") == 2
    corners = chart_corners(frame)
    adjusted = corners.copy()
    adjusted[1] += [-2, 1]
    result, _ = measure(
        frame, frame, frame, "COLORCHECKER_24", {"raw": adjusted, "jpeg": adjusted}
    )
    assert result["metrics"]["delta_e00_gray_mean"] == 0
    with pytest.raises(ValueError, match="four corners"):
        chart_corners(np.zeros((32, 32, 3)))
    with pytest.raises(ValueError, match="convex"):
        warp(frame, corners[[0, 2, 1, 3]], 10, 10)


def test_scene_geometry_and_emd():
    from scipy.ndimage import zoom

    y, x = np.mgrid[0:50, 0:70]
    image = np.stack((0.2 + x / 110, 0.15 + y / 75, 0.25 + (x + y) / 250), axis=-1)
    larger = zoom(image, (2, 2, 1), order=1)
    with pytest.raises(ValueError, match="Different framing"):
        measure(image, larger, image, "SCENE_APPROXIMATE", {})
    geo = {
        "raw": [[0, 0], [69, 0], [69, 49], [0, 49]],
        "jpeg": [[0, 0], [139, 0], [139, 99], [0, 99]],
    }
    res, groups = measure(image, larger, image, "SCENE_APPROXIMATE", geo)
    assert len(res["actual"]) == 32 and res["lightness_emd"] < 1e-6
    assert sum(res["weights"]) == 96 * 72
    darker, _ = measure(image, larger * 0.8, image, "SCENE_APPROXIMATE", geo, groups)
    assert darker["lightness_emd"] > 1 and darker["loss"] > res["loss"]


def test_mpo_primary_not_thumbnail(tmp_path):
    exif = Image.Exif()
    exif[0xA001] = 1
    path = tmp_path / "sony.jpg"
    primary = Image.new("RGB", (36, 24), "red")
    primary.save(
        path,
        format="MPO",
        save_all=True,
        append_images=[Image.new("RGB", (12, 8), "blue")],
        exif=exif,
    )
    pixels = jpeg_primary(path)
    assert pixels.shape == (24, 36, 3) and pixels[0, 0, 0] > 245
    primary.save(path)
    with pytest.raises(ValueError, match="sRGB"):
        jpeg_primary(path)


def test_portable_predictions_match_shared_vectors():
    model = read_json(SHARED / "test_vectors/surrogate_model.sample.json")
    for case in read_json(SHARED / "test_vectors/surrogate_predictions.v1.json")[
        "cases"
    ]:
        values, var, ood = predict(model, case["features"])
        assert values[0] == pytest.approx(case["expected_outputs"], abs=1e-10)
        assert bool(ood[0]) == case["out_of_domain"] and np.all(var >= 0)


def test_manual_card_round_trip_before_capture(tmp_path):
    cam = MockA7C2Camera(SHARED, tmp_path / "backups")
    cfg = read_json(CFG)
    _, pinned = lock_state(cam, cfg)
    key = "pp.Saturation"
    cam.values[key]["write"] = False
    used = []

    def guide(cards):
        used.append(cards)
        for c in cards:
            cam.values[c["property"]]["value"] = c["target"]
        return True

    frame = capture_at(cam, cfg, pinned, {key: -8}, tmp_path / "frame", guide)
    assert (
        frame["origin"] == "SIMULATED"
        and used[0][0]["target"] == -8
        and used[1][0]["target"] == 0
    )
    assert not cam.events and cam.values[key]["value"] == 0
    with pytest.raises(SafetyError, match="readback"):
        capture_at(cam, cfg, pinned, {key: -4}, tmp_path / "bad", lambda cards: True)
    assert not (tmp_path / "bad").exists()


def test_exposure_and_mode_guards(tmp_path):
    cam = MockA7C2Camera(SHARED, tmp_path)
    cfg = read_json(CFG)
    with pytest.raises(SafetyError, match="common fixed ISO"):
        lock_state(cam, {**cfg, "gamma_iso_ranges": [[100, 200], [200, 400]]})
    cfg["gamma_iso_ranges"] = [[100, 200], [100, 400]]
    _, pinned = lock_state(cam, cfg)
    cam.values["kelvin"]["value"] = 4000
    with pytest.raises(SafetyError, match="context or exposure changed"):
        capture_at(cam, cfg, pinned, {"pp.Saturation": 0}, tmp_path / "bad", None)
    state = cam.observe()
    with pytest.raises(SafetyError, match="outside active mode"):
        search_space(state, {"domains": {"look.Contrast": [0, 1]}})
    cam = MockA7C2Camera(SHARED, tmp_path, "CREATIVE_LOOK")
    cam.monochrome = True
    for look in ["BW", "SE"]:
        cam.values["look_base"]["value"] = look
        assert set(
            search_space(
                cam.observe(),
                {"domains": {"look.Saturation": [0, 1], "look.Contrast": [0, 1]}},
            )
        ) == {"look.Contrast"}


def test_held_out_and_restore_on_capture_error(tmp_path, monkeypatch):
    cam = MockA7C2Camera(SHARED, tmp_path / "backups")
    cfg = read_json(CFG)
    with pytest.raises(ValueError, match="validation scene"):
        run(
            cam,
            SampleStore(tmp_path / "db"),
            cfg,
            SHARED / "test_vectors/identity_17.cube",
            tmp_path / "out",
        )
    cam.apply({"pp.Saturation": 1}, trial=True)
    _, pinned = lock_state(cam, cfg)

    def fail(_):
        raise OSError("transfer interrupted")

    monkeypatch.setattr(cam, "_capture", fail)
    with pytest.raises(OSError):
        capture_at(cam, cfg, pinned, {"pp.Saturation": -4}, tmp_path / "bad", None)
    assert cam.values["pp.Saturation"]["value"] == 0 and not cam.pending


def test_gp_acquisition_and_sensitivity():
    space = {f"k{i}": list(range(5)) for i in range(12)}
    rng = np.random.default_rng(7)
    xs = [dict(zip(space, map(int, rng.integers(5, size=12)))) for _ in range(14)]
    history = [dict(params=x, loss=x["k0"] * 2 + abs(x["k1"] - 2)) for x in xs]
    options = candidates(space, history, 3)
    assert any(len({r[k] for r in options}) == 1 for k in space)
    assert acquisition(options, history, 0, space) in options


def test_interrupted_capture_transaction_is_recoverable(tmp_path):
    cam = MockA7C2Camera(SHARED, tmp_path / "backups")
    cam.apply({"pp.Saturation": 1}, trial=True)
    path = cam.apply({"pp.Saturation": -5}, temporary_capture=True)["backup"]
    restarted = MockA7C2Camera(SHARED, tmp_path / "backups")
    restarted.values = cam.values
    with pytest.raises(SafetyError, match="Restore interrupted"):
        restarted.capture(tmp_path / "blocked")
    restarted.restore(path)
    assert restarted.values["pp.Saturation"]["value"] == 0
    assert read_json(Path(path))["phase"] == "RESTORED"


def test_chart_cli_creates_24_measured_patches(tmp_path):
    from sony_lut_studio.optimizer.cli import main

    cfg = read_json(CFG)
    cfg.update(calibration_mode="COLORCHECKER_24", budget=2)
    config = tmp_path / "config.json"
    config.write_text(json.dumps(cfg), encoding="utf8")
    out = tmp_path / "chart"
    main(
        [
            "fit",
            "--device",
            "mock",
            "--shared",
            str(SHARED),
            "--db",
            str(tmp_path / "db"),
            "--config",
            str(config),
            "--out",
            str(out),
            "--lut",
            str(SHARED / "test_vectors/identity_17.cube"),
        ]
    )
    s = read_json(out / "validation/calibration_session.v1.json")
    assert (
        len(s["samples"]) == 24
        and s["confidence"] == "HIGH"
        and s["origin"] == "SIMULATED"
    )


def test_hardware_preflight_requires_geometry_and_fixed_controls(tmp_path):
    cam = MockA7C2Camera(SHARED, tmp_path)
    cfg = read_json(CFG)
    state = cam.observe()
    state.update(origin="HARDWARE_VERIFIED", host_pair=True, single_shot=True)
    for key, value in {
        "focus_mode": 1,
        "white_balance": 256,
        "exposure_mode": 1,
        "shutter": 65536 + 160,
        "aperture": 180,
    }.items():
        state["properties"][key] = {"read": True, "value": value}
    cam.observe = lambda: state
    cfg["fixed_setup_confirmed"] = True
    with pytest.raises(SafetyError, match="matched RAW and JPEG"):
        lock_state(cam, cfg)
    cfg["geometry"] = {
        "raw": [[0, 0], [5, 0], [5, 5], [0, 5]],
        "jpeg": [[0, 0], [5, 0], [5, 5], [0, 5]],
    }
    assert lock_state(cam, cfg)[0]["origin"] == "HARDWARE_VERIFIED"
    state["properties"]["focus_mode"]["value"] = 3
    with pytest.raises(SafetyError, match="MF"):
        lock_state(cam, cfg)


def test_both_modes_two_luts_and_independent_cold_control(tmp_path):
    path = ROOT / "desktop_windows/scripts/phase3_benchmark.py"
    spec = importlib.util.spec_from_file_location("phase3_benchmark", path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    out = tmp_path / "acceptance"
    summary = module.benchmark(out)
    for mode in ("PP", "CREATIVE_LOOK"):
        first, warm, cold = [r for r in summary if r["mode"] == mode]
        assert first["total"] <= 25 and first["best"] < 0.5 * first["first"]
        assert (
            warm["previous"] >= 3
            and cold["previous"] == 0
            and warm["total"] < cold["total"]
        )
        assert warm["best"] <= cold["best"] + 0.01
        model = read_json(out / (mode + "-warm") / "surrogate_model.v1.json")
        Contracts(SHARED).validate("surrogate_model", model)
        assert model["mode"] == mode and model["training_origin"] == "SIMULATED"
        assert model["training_sample_count"] > warm["previous"]
        r = read_json(out / (mode + "-warm") / "report.json")
        assert r["validation"]["session_id"] != r["best"]["session_id"]
        assert r["environment"] != r["validation_environment"]
    assert len(read_json(out / "comparison.json")) == 2
    a = read_json(out / "PP-first/report.json")
    b = read_json(out / "CREATIVE_LOOK-first/report.json")
    with pytest.raises(ValueError):
        compare([a, {**b, "origin": "HARDWARE_VERIFIED"}])
    with sqlite3.connect(out / "history.sqlite") as db:
        row = db.execute("SELECT scope FROM captures LIMIT 1").fetchone()
        receipts = db.execute("SELECT COUNT(*) FROM receipts").fetchone()[0]
        assert receipts == sum(r["total"] for r in summary if r["run"] != "cold")
        assert db.execute("SELECT COUNT(*) FROM captures").fetchone()[0] < receipts
    store = SampleStore(out / "history.sqlite")
    rows = store.rows(row[0])
    params, s = rows[0]
    with pytest.raises(ValueError, match="cohort"):
        train(
            [rows[0], (params, {**s, "origin": "HARDWARE_VERIFIED"})], Contracts(SHARED)
        )
    with pytest.raises(sqlite3.IntegrityError):
        store.add(row[0], params, s, Contracts(SHARED))
    with pytest.raises(Exception, match="pattern|match"):
        Contracts(SHARED).validate(
            "calibration_session", {**s, "origin": "HARDWARE_VERIFIED"}
        )
