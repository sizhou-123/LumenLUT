"""Fit bounded, quantized theoretical control responses on a common sRGB grid."""

import json
from copy import deepcopy
from pathlib import Path

import numpy as np
from scipy.optimize import lsq_linear

from .spaces import decode, lab, target_srgb, delta_E_CIE2000


def fit(base, target, sectors, mode):
    # Each column approximates the effect of one menu click in Lab.
    # These slopes are initial engineering assumptions, not camera measurements.
    light, a, b = base.T
    columns, controls, bounds = [], [], []

    def control(key, lo, hi, dl=0, da=0, db=0):
        controls.append(key)
        bounds.append((lo, hi))
        columns.append(
            np.stack(np.broadcast_arrays(dl, da, db, light)[:3], axis=-1).ravel()
        )

    control("amber_blue", -7, 7, db=1.5)
    control("green_magenta", -7, 7, da=1.5)
    if mode == "PP":
        control("black_level", -15, 15, dl=(1 - light / 100) ** 2)
        control("black_gamma", -7, 7, dl=2 * (1 - light / 100) * light / 100)
        control("saturation", -32, 32, da=a / 32, db=b / 32)
        control("color_phase", -7, 7, da=-b * np.pi / 90, db=a * np.pi / 90)
        for axis, sector in zip("RYGCBM", sectors.T, strict=True):
            control(
                "depth_" + axis,
                -7,
                7,
                dl=-sector,
                da=a * sector / 100,
                db=b * sector / 100,
            )
    else:
        control("contrast", -9, 9, dl=(light - 50) / 25)
        control("highlights", -9, 9, dl=2 * (light / 100) ** 2)
        control("shadows", -9, 9, dl=2 * (1 - light / 100) ** 2)
        control("saturation", -9, 9, da=a / 12, db=b / 12)
    design = np.column_stack(columns)
    coeff = np.rint(
        lsq_linear(
            design, (target - base).ravel(), bounds=np.array(bounds).T, method="bvls"
        ).x
    )
    predicted = base + (design @ coeff).reshape(base.shape)
    error = delta_E_CIE2000(target, predicted)
    mean = float(error.mean())
    p95 = float(np.percentile(error, 95))
    score = max(mean, p95 / 2)
    neutral = np.linalg.norm(base[:, 1:], axis=1) < 0.1
    residual = target - predicted
    # Remove the fitted global phase before measuring remaining hue errors.
    chromatic = (np.linalg.norm(target[:, 1:], axis=1) > 10) & (
        np.linalg.norm(predicted[:, 1:], axis=1) > 10
    )
    angles = np.arctan2(target[chromatic, 2], target[chromatic, 1]) - np.arctan2(
        predicted[chromatic, 2], predicted[chromatic, 1]
    )
    shadows = neutral & (light < 30)
    highlights = neutral & (light > 70)
    split_error = np.linalg.norm(
        residual[highlights, 1:].mean(0) - residual[shadows, 1:].mean(0)
    )
    return {
        "residual_hue_rms_deg": float(
            np.degrees(np.sqrt(np.mean(np.angle(np.exp(1j * angles)) ** 2)))
        )
        if angles.size
        else None,
        "residual_split_tone_ab": float(split_error),
        "controls": dict(zip(controls, map(int, coeff), strict=True)),
        "model_mean_de00": mean,
        "model_p95_de00": p95,
        "tone_rmse_L": float(np.sqrt(np.mean(residual[neutral, 0] ** 2))),
        "six_axis_mean_de00": {
            axis: float(np.average(error, weights=w))
            for axis, w in zip("RYGCBM", sectors.T)
        },
        "grade": "ABCD"[int(np.searchsorted([2, 5, 10], score))],
    }


def analyze(cube, source, output):
    axis = np.linspace(0, 1, 13)
    rgb = np.stack(np.meshgrid(axis, axis, axis, indexing="ij"), axis=-1).reshape(-1, 3)
    xyz = decode(rgb, "sRGB")
    base = lab(xyz)
    target = lab(decode(target_srgb(xyz, cube, source, output), "sRGB"))
    primaries = np.array(
        [[1, 0, 0], [1, 1, 0], [0, 1, 0], [0, 1, 1], [0, 0, 1], [1, 0, 1]]
    )
    anchors = lab(decode(primaries, "sRGB"))[:, 1:]
    chroma = np.linalg.norm(base[:, 1:], axis=1)
    cosines = (base[:, 1:] @ anchors.T) / (
        np.maximum(chroma, 1e-8)[:, None] * np.linalg.norm(anchors, axis=1)
    )
    sectors = np.maximum(cosines, 0) ** 8
    sectors /= np.maximum(sectors.sum(axis=1, keepdims=True), 1e-12)
    sectors *= np.minimum(chroma / 40, 1)[:, None]
    colorful = (chroma > 20) & (np.linalg.norm(target[:, 1:], axis=1) > 10)
    angle = np.arctan2(target[:, 2], target[:, 1]) - np.arctan2(base[:, 2], base[:, 1])
    phase = np.angle(np.exp(1j * angle[colorful]).mean()) if colorful.any() else 0
    twist = np.angle(np.exp(1j * (angle[colorful] - phase)))
    neutral = rgb.max(axis=1) == rgb.min(axis=1)
    shift = target[neutral] - base[neutral]
    split = np.linalg.norm(shift[-4:, 1:].mean(0) - shift[:4, 1:].mean(0))
    paths = {m: fit(base, target, sectors, m) for m in ("PP", "CREATIVE_LOOK")}
    return {
        "origin": "OFFLINE_THEORETICAL",
        "hardware_status": "UNVERIFIED_ON_HARDWARE",
        "grid_samples": len(rgb),
        "tone_curve_L": target[neutral, 0].tolist(),
        "neutral_ab_shift": shift[:, 1:].mean(0).tolist(),
        "global_hue_shift_deg": float(np.degrees(phase)),
        "hue_twist_rms_deg": float(np.degrees(np.sqrt(np.mean(twist**2))))
        if twist.size
        else None,
        "split_tone_ab_distance": float(split),
        "models": paths,
        "recommended_mode": min(paths, key=lambda m: paths[m]["model_mean_de00"]),
        "limitations": [
            "档位响应采用理论近似；色相扭曲和分离色调需查看残差并实拍确认。"
        ],
    }


def settings_for(mode, coefficients):
    defaults = json.loads(
        Path(__file__).with_name("default_settings.json").read_text(encoding="utf-8")
    )
    settings = deepcopy(defaults[mode])
    params = settings["parameters"]
    for name, value in coefficients.items():
        if name in ("amber_blue", "green_magenta"):
            settings["white_balance"][name] = value
        elif name.startswith("depth_"):
            params["color_depth"][name[-1]] = value
        elif name == "black_gamma":
            params[name]["level"] = value
        else:
            params[name] = value
    return settings
