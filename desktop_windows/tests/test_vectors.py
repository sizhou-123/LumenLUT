from math import exp
from pathlib import Path

import pytest

from sony_lut_studio.contracts import read_json


VECTORS = Path(__file__).resolve().parents[2] / "shared" / "test_vectors"


def test_identity_cube_grid():
    vector = read_json(VECTORS / "color.v1.json")["identity_lut"]
    lines = (VECTORS / vector["file"]).read_text(encoding="ascii").splitlines()
    assert "LUT_3D_SIZE 17" in lines
    assert "DOMAIN_MIN 0 0 0" in lines
    assert "DOMAIN_MAX 1 1 1" in lines
    rows = [tuple(map(float, line.split())) for line in lines if line[0].isdigit()]
    assert len(rows) == 17 ** 3
    assert rows == [
        (r / 16, g / 16, b / 16) for b in range(17) for g in range(17) for r in range(17)
    ]
    assert vector["node_order_fast_to_slow"] == "RGB"
    for case in vector["cases"]:
        assert case["rgb"] == case["expected_rgb"]


def test_color_fixture_values_and_tolerance():
    fixture = read_json(VECTORS / "color.v1.json")
    white = fixture["lab_reference_white_xyz"]
    for case in fixture["xyz_to_lab"]:
        fractions = [x / w for x, w in zip(case["xyz"], white, strict=True)]
        # All three fixture cases are perfectly neutral.
        assert fractions == [fractions[1]] * 3
        expected_l = 116 * fractions[1] ** (1 / 3) - 16 if fractions[1] else 0
        assert case["expected_lab"] == pytest.approx([expected_l, 0, 0], abs=1e-10)
    assert fixture["delta_e00_tolerance"] == 1e-4
    # Reference outputs transcribed from Sharma et al.; Phase 1 tests the implementation.
    assert [row["expected"] for row in fixture["delta_e00"]] == [2.0425, 2.8615, 2.3669, 7.2195, 0]


def test_synthetic_surrogate_fixture_numbers():
    predictions = read_json(VECTORS / "surrogate_predictions.v1.json")
    model = read_json(VECTORS / predictions["model_file"])
    assert model["training_origin"] == "SIMULATED"
    for case in predictions["cases"]:
        pairs = list(zip(case["features"], model["features"], strict=True))
        scaled = [(x - field["mean"]) / field["scale"] for x, field in pairs]
        activations = [
            exp(-model["kernel_gamma"] * sum((x - c) ** 2 for x, c in zip(scaled, center, strict=True)))
            for center in model["centers"]
        ]
        values = [
            output["bias"] + sum(a * w[pos] for a, w in zip(activations, model["weights"], strict=True))
            for pos, output in enumerate(model["outputs"])
        ]
        assert values == pytest.approx(case["expected_outputs"], abs=predictions["absolute_tolerance"], rel=0)
        assert case["out_of_domain"] == any(
            not field["minimum"] <= x <= field["maximum"] for x, field in pairs
        )
