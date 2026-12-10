from copy import deepcopy
import importlib.util
from pathlib import Path

import numpy as np
import pytest
from PIL import Image

from sony_lut_studio.camera.control import CATALOG, SafetyError
from sony_lut_studio.camera.mock import MockA7C2Camera
from sony_lut_studio.camera.windows import CrSdkA7C2Camera
from sony_lut_studio.contracts import read_json

ROOT = Path(__file__).resolve().parents[2]
SHARED = ROOT / "shared"
KEY = "pp.Saturation"


@pytest.fixture
def cam(tmp_path):
    return MockA7C2Camera(SHARED, tmp_path / "backups")


def test_passive_probe(cam):
    matrix = cam.capability()
    assert set(matrix["properties"]) == set(CATALOG)
    assert matrix["origin"] == "SIMULATED"
    assert matrix["properties"][KEY]["write"] == "REPORTED_WRITABLE"
    assert not cam.events and not cam.directory.exists()
    del cam.values[KEY]
    assert cam.capability()["properties"][KEY]["read"] == "UNVERIFIED"


def test_trial_application_backup_and_restore(cam, monkeypatch):
    start = cam.observe()
    original = cam._set

    def observed_set(key, value):
        record = read_json(cam.pending)
        assert record["phase"] == "PENDING" and key in record["attempted"]
        assert record["state"]["properties"]["white_balance"]["read"]
        original(key, value)

    monkeypatch.setattr(cam, "_set", observed_set)
    assert cam.apply({KEY: 1})["manual"][0]["status"] == "MANUAL_REQUIRED"
    trial = cam.apply({KEY: 2}, trial=True)
    assert cam.events == [(KEY, 2), (KEY, 0)]
    assert read_json(Path(trial["backup"]))["phase"] == "RESTORED"
    assert cam.capability()["properties"][KEY]["readback"] == "MATCHED"
    result = cam.apply({KEY: 3, "iso": 200})
    assert result["manual"][0]["property"] == "iso"
    assert cam.values[KEY]["value"] == 3
    backup = Path(result["backup"])
    assert read_json(backup)["phase"] == "APPLIED"
    cam.restore(backup)
    assert cam.observe() == start
    cam.restore(backup)
    assert len(cam.events) == 4


def test_readback_aborts_and_restart_recovery(cam, tmp_path):
    cam.drop_write = KEY
    with pytest.raises(SafetyError, match="Readback mismatch"):
        cam.apply({KEY: 1}, trial=True)
    assert cam.capability()["properties"][KEY]["readback"] == "MISMATCHED"
    restarted = MockA7C2Camera(SHARED, cam.directory)
    with pytest.raises(SafetyError, match="interrupted"):
        restarted.capture(tmp_path / "frame")
    restarted.restore(cam.pending)
    assert restarted.apply({KEY: 1}, trial=True)["backup"]


def test_partial_failure_restores_prior_writes(cam):
    second = "pp.ColorPhase"
    for key in (KEY, second):
        cam.apply({key: 2}, trial=True)
    cam.drop_write = second
    with pytest.raises(SafetyError):
        cam.apply({KEY: 3, second: 1})
    assert cam.values[KEY]["value"] == 3
    cam.restore(cam.pending)
    assert cam.values[KEY]["value"] == 0


@pytest.mark.parametrize(
    "case",
    [
        "static",
        "mixed",
        "unknown",
        "failed_backup",
        "unreadable_wb",
        "other_bank",
        "range",
        "readonly",
    ],
)
def test_zero_writes_on_guard(cam, case, tmp_path):
    changes = {KEY: 2}
    if case == "static":
        cam.static_ok = False
    if case == "mixed":
        changes["look.Contrast"] = 2
    if case == "unknown":
        changes = {"arbitrary": 1}
    if case == "failed_backup":
        cam.directory.write_text("file")
    if case == "unreadable_wb":
        cam.values["white_balance"]["read"] = False
    if case == "other_bank":
        changes = {"look.Contrast": 2}
    if case == "range":
        changes = {KEY: 255}
    if case == "readonly":
        cam.values[KEY]["write"] = False
    if case in ("other_bank", "readonly"):
        assert cam.apply(changes, trial=True)["manual"]
    else:
        with pytest.raises((SafetyError, OSError)):
            cam.apply(changes, trial=True)
    assert not cam.events


def test_no_cross_context_writes(cam):
    trial = cam.apply({KEY: 2}, trial=True)
    cam.values["iso"]["value"] = 200
    assert cam.apply({KEY: 2})["backup"] is None
    with pytest.raises(SafetyError, match="different camera or bank"):
        cam.restore(trial["backup"])


def test_capture_uses_separate_bank_and_is_explicitly_synthetic(tmp_path):
    cam = MockA7C2Camera(SHARED, tmp_path / "backups", "CREATIVE_LOOK")
    cam.monochrome = True
    assert cam.apply({"look.Saturation": 2}, trial=True)["manual"]
    cam.monochrome = False

    # Record the same scene under two settings.
    def capture(name):
        folder = tmp_path / name
        manifest = cam.capture(folder)
        assert manifest["origin"] == "SIMULATED"
        np.testing.assert_equal(
            np.load(folder / manifest["linear"]).shape, (96, 128, 3)
        )
        return np.asarray(Image.open(folder / manifest["jpeg"]))

    first = capture("before")
    cam.apply({"look.Contrast": 4}, trial=True)
    change = cam.apply({"look.Contrast": 4})
    assert np.any(capture("after") != first)
    cam.restore(change["backup"])
    np.testing.assert_array_equal(capture("restored"), first)
    with pytest.raises(FileExistsError):
        capture("after")
    cam.static_ok = False
    with pytest.raises(SafetyError):
        capture("invalid")


def test_pp_synthetic_response(cam, tmp_path):
    folder = tmp_path / "first"
    cam.capture(folder)
    cam.apply({KEY: -5}, trial=True)
    cam.apply({KEY: -5})
    second = tmp_path / "second"
    cam.capture(second)
    assert (folder / "SIMULATED.jpg").read_bytes() != (
        second / "SIMULATED.jpg"
    ).read_bytes()


def test_missing_bridge_fails_closed(tmp_path):
    with pytest.raises(SafetyError, match="SDK bridge"):
        CrSdkA7C2Camera(SHARED, tmp_path, tmp_path, tmp_path)


def test_probe_script(tmp_path, monkeypatch):
    spec = importlib.util.spec_from_file_location(
        "probe", ROOT / "desktop_windows/scripts/probe_a7cm2_crsdk.py"
    )
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    out = tmp_path / "matrix.json"
    args = [
        "--sdk-dir",
        str(tmp_path),
        "--bridge-dir",
        str(tmp_path),
        "--output",
        str(out),
    ]
    assert module.main(args) == 1 and not out.exists()

    class TestSession(MockA7C2Camera):
        def __init__(self, shared, backups, bridge_dir, sdk_dir):
            super().__init__(shared, tmp_path / "backups")

        def __enter__(self):
            return self

        def __exit__(self, *exc):
            pass

    monkeypatch.setattr(module, "CrSdkA7C2Camera", TestSession)
    assert module.main(args + ["--trial", KEY, "2"]) == 0
    matrix = read_json(out)
    assert (
        matrix["origin"] == "SIMULATED"
        and matrix["properties"][KEY]["readback"] == "MATCHED"
    )
    assert module.main(args + ["--trial", "iso", "200"]) == 2


def test_header_generator_uses_only_declared_property_symbols(tmp_path):
    spec = importlib.util.spec_from_file_location(
        "gen", ROOT / "desktop_windows/crsdk_bridge/generate_sdk_tables.py"
    )
    gen = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(gen)
    (tmp_path / "CrDeviceProperty.h").write_text(
        "enum Code {CrDeviceProperty_PictureProfile_Gamma};"
    )
    header = tmp_path / "IDeviceCallback.h"
    header.write_text(
        "class C { virtual void OnConnected(int v)=0; virtual void OnDisconnected(int e)=0;"
        "virtual void OnError(int e)=0; virtual void OnCompleteDownload(wchar_t* filename)=0; };"
    )
    gen.generate(tmp_path, tmp_path)
    assert '"pp.Gamma"' in (tmp_path / "catalog.inc").read_text()
    assert '"pp.Saturation"' not in (tmp_path / "catalog.inc").read_text()
    assert "downloaded(filename)" in (tmp_path / "callbacks.inc").read_text()
    header.write_text("class C {};")
    with pytest.raises(ValueError, match="Unsupported SDK"):
        gen.generate(tmp_path, tmp_path)


@pytest.mark.parametrize(
    ("key", "value"),
    [
        ("format", "RAW"),
        ("format", "HEIF"),
        ("hlg", "On"),
        ("space", "AdobeRGB"),
        ("exposure_mode", "MOVIE"),
    ],
)
def test_each_static_precondition(cam, key, value, tmp_path):
    cam.values[key]["value"] = value
    with pytest.raises(SafetyError):
        cam.apply({KEY: 2}, trial=True)
    with pytest.raises(SafetyError):
        cam.capture(tmp_path / "unavailable")
    assert not cam.events


def test_wb_adjustment_roundtrip(cam, tmp_path):
    cam.apply({"wb_ab": 2}, trial=True)
    snap = cam.apply({"wb_ab": 1})["backup"]
    assert cam.values["wb_ab"]["value"] == 1
    cam.restore(snap)
    assert cam.values["wb_ab"]["value"] == 0


def test_restore_detects_collateral_changes(cam):
    cam.apply({KEY: 2}, trial=True)
    path = cam.apply({KEY: 3})["backup"]
    cam.values["pp.ColorPhase"]["value"] = 6
    with pytest.raises(SafetyError, match="Restore verification failed"):
        cam.restore(path)
    assert read_json(Path(path))["phase"] == "PENDING"
    cam.values["pp.ColorPhase"]["value"] = 0
    cam.restore(path)
    assert not cam.pending


def test_verified_capability_downgrades_if_now_read_only(cam):
    cam.apply({KEY: 2}, trial=True)
    cam.values[KEY]["write"] = False
    assert cam.capability()["properties"][KEY]["write"] == "READ_ONLY"
