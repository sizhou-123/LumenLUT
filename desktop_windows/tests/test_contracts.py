from copy import deepcopy
from hashlib import sha256
from pathlib import Path

import pytest
from jsonschema import ValidationError

from sony_lut_studio.contracts import Contracts, read_json


SHARED = Path(__file__).resolve().parents[2] / "shared"
VECTORS = SHARED / "test_vectors"
SAMPLES = {
    "pp": ("recipe", "recipe.pp.sample.json"),
    "look": ("recipe", "recipe.creative_look.sample.json"),
    "calibration": ("calibration_session", "calibration_session.sample.json"),
    "model": ("surrogate_model", "surrogate_model.sample.json"),
    "capability": ("camera_capability", "camera_capability.sample.json"),
}
REMOVE = object()


@pytest.fixture(scope="module")
def contracts():
    return Contracts(SHARED)


def sample(name):
    kind, file = SAMPLES[name]
    return kind, read_json(VECTORS / file)


def edit(document, path, value):
    *parents, leaf = path.split("/")
    for key in parents:
        document = document[int(key)] if isinstance(document, list) else document[key]
    key = int(leaf) if isinstance(document, list) else leaf
    if value is REMOVE:
        del document[key]
    else:
        document[key] = value


@pytest.mark.parametrize("name", SAMPLES)
def test_expected_example_passes(contracts, name):
    contracts.validate(*sample(name))


@pytest.mark.parametrize(("name", "path", "value"), [
    ("pp", "schema_version", 2),
    ("pp", "created_at", "2026-02-30T12:00:00Z"),
    ("pp", "created_at", "2026-11-25T12:00:00"),
    ("pp", "source_lut/sha256", "not-a-sha"),
    ("pp", "settings/slot", "PPLUT1"),
    ("pp", "settings/slot", "Custom Look 1"),
    ("pp", "settings/parameters/gamma", "S-Log2"),
    ("pp", "settings/parameters/gamma", "HLG2"),
    ("pp", "settings/parameters/color_mode", "BT.2020"),
    ("pp", "settings/parameters/base_look", "ST"),
    ("pp", "settings/parameters/dro", "Auto"),
    ("pp", "settings/parameters/saturation", -33),
    ("pp", "settings/parameters/black_level", 16),
    ("pp", "settings/parameters/black_gamma/level", 8),
    ("pp", "settings/parameters/color_depth/G", -8),
    ("pp", "settings/parameters/color_depth/M", REMOVE),
    ("pp", "settings/parameters/knee/slope", 6),
    ("pp", "settings/parameters/knee/point_percent", 93),
    ("pp", "settings/parameters/detail/level", -8),
    ("pp", "settings/white_balance/kelvin", 5000),
    ("pp", "settings/white_balance/green_magenta", 7.5),
    ("pp", "settings/white_balance/amber_blue", 0.25),
    ("pp", "settings/static_capture/color_space", "AdobeRGB"),
    ("pp", "settings/static_capture/heif", True),
    ("pp", "settings/static_capture/hlg_still", True),
    ("pp", "settings/exposure_compensation_ev", 1.25),
    ("pp", "calibration/metrics", {"delta_e00_mean": 0}),
    ("look", "settings/static_capture/picture_profile_off", False),
    ("look", "settings/parameters/base_look", "BW"),
    ("look", "settings/parameters/base_look", "SE"),
    ("look", "settings/parameters/saturation", REMOVE),
    ("look", "settings/parameters/color_depth", {"R": 0}),
    ("look", "settings/parameters/sharpness_range", 0),
    ("look", "settings/parameters/contrast", 10),
    ("look", "settings/slot", "Custom Look 7"),
    ("calibration", "settings/static_capture/file_format", "JPEG"),
    ("calibration", "calibration_mode", "COLORCHECKER_24"),
    ("calibration", "actual_exposure/iso", 0),
    ("calibration", "raw/file_name", "fixture.jpg"),
    ("calibration", "samples/0/target_lab", [50, 0]),
    ("calibration", "samples/0/jpeg_lab", [101, 0, 0]),
    ("calibration", "metrics/delta_e00_mean", -0.01),
    ("model", "features/0/scale", 0),
    ("model", "features/0/minimum", 3),
    ("model", "features/0/name", "saturation"),
    ("model", "outputs/0/name", "gray.a"),
    ("model", "outputs/0/bias", float("inf")),
    ("model", "outputs/0/residual_variance", -0.25),
    ("model", "centers/0", [0]),
    ("model", "weights/0", [2, 0, 1]),
    ("model", "weights", [[2, 0]]),
    ("capability", "transport", "ANDROID_WIFI"),
    ("capability", "properties/picture_profile.gamma/write", "VERIFIED_WRITABLE"),
    ("capability", "properties/picture_profile.gamma/readback", "MATCHED"),
    ("capability", "iso_by_gamma", {"S-Log2": [100]}),
    ("capability", "iso_by_gamma", {"Still": [100, 100]}),
])
def test_rejects_invalid_exchange_data(contracts, name, path, value):
    kind, document = sample(name)
    edit(document, path, value)
    with pytest.raises(ValidationError):
        contracts.validate(kind, document)


@pytest.mark.parametrize("base_look", ["BW", "SE"])
def test_monochrome_look_requires_saturation_omitted(contracts, base_look):
    kind, doc = sample("look")
    doc["settings"]["parameters"]["base_look"] = base_look
    del doc["settings"]["parameters"]["saturation"]
    contracts.validate(kind, doc)


def test_hlg_knee_and_black_gamma_constraints(contracts):
    kind, doc = sample("pp")
    params = doc["settings"]["parameters"]
    params.update(gamma="HLG2", color_mode="BT.2020")
    params["knee"]["slope"] = 5
    contracts.validate(kind, doc)
    params["black_gamma"]["level"] = 1
    with pytest.raises(ValidationError):
        contracts.validate(kind, doc)
    params["black_gamma"]["level"] = 0
    params["knee"] = {"mode": "Auto", "auto_max_point_percent": 100, "auto_sensitivity": "Low"}
    with pytest.raises(ValidationError):
        contracts.validate(kind, doc)
    params.update(gamma="Movie", color_mode="Movie")
    contracts.validate(kind, doc)


def test_duplicate_calibration_sample_ids(contracts):
    kind, doc = sample("calibration")
    doc["samples"].append(deepcopy(doc["samples"][0]))
    with pytest.raises(ValidationError, match="IDs must be unique"):
        contracts.validate(kind, doc)


def test_android_transport_shape_and_verified_write_requires_read(contracts):
    kind, doc = sample("capability")
    doc["transport"] = "ANDROID_USB_PTP_SDIO"
    contracts.validate(kind, doc)
    doc["origin"] = "HARDWARE_VERIFIED"  # Exercise the schema branch only.
    prop = doc["properties"]["picture_profile.gamma"]
    prop.update(write="VERIFIED_WRITABLE", readback="MATCHED")
    contracts.validate(kind, doc)
    prop["read"] = "UNSUPPORTED"
    with pytest.raises(ValidationError):
        contracts.validate(kind, doc)


@pytest.mark.parametrize("name", ["pp", "look", "calibration"])
def test_fixture_uses_actual_lut_digest(name):
    _, document = sample(name)
    source = document["source_lut"]
    assert source["sha256"] == sha256((VECTORS / source["name"]).read_bytes()).hexdigest()


@pytest.mark.parametrize("invalid_json", ['{"value": NaN}', '{"slot": "PP1", "slot": "PP2"}'])
def test_rejects_ambiguous_json(tmp_path, invalid_json):
    path = tmp_path / "invalid.json"
    path.write_text(invalid_json, encoding="utf-8")
    with pytest.raises(ValueError):
        read_json(path)


def test_profile_iso_and_search_defaults():
    camera = read_json(SHARED / "camera_profiles" / "ilce_7cm2.json")["x-camera"]
    assert set(camera["default_sdr_gamma_candidates"]).isdisjoint(camera["explicit_log_hdr_opt_in"])
    assert camera["iso_gamma"]["allowed_iso_source"] == "HARDWARE_PROBE"
    assert camera["iso_gamma"]["require_actual_iso_readback"]
    assert camera["iso_gamma"]["require_exposure_recheck_after_switch"]
    assert camera["manual_knee_disabled_slope"] == 5
