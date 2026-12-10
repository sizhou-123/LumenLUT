"""Deterministic lab-only device. RAW-like samples are linear NumPy arrays."""

from copy import deepcopy
import numpy as np
from PIL import Image

from .control import AbstractCamera, CATALOG, persist


class MockA7C2Camera(AbstractCamera):
    settle_seconds = 0

    def __init__(self, shared, directory, mode="PP"):
        super().__init__(shared, directory)
        self.mode = mode
        self.static_ok = True
        self.monochrome = False
        self.validation_scene = False
        self.chart_scene = False
        self.drop_write = None
        self.events = []
        self.values = {}
        ranges = {
            "pp.BlackLevel": (-15, 15),
            "pp.Saturation": (-32, 32),
            "pp.ColorPhase": (-7, 7),
            "pp.BlackGammaLevel": (-7, 7),
            "pp.KneeManualSet_Slope": (-5, 5),
            "pp.DetailLevel": (-7, 7),
            "look.Contrast": (-9, 9),
            "look.Highlights": (-9, 9),
            "look.Shadows": (-9, 9),
            "look.Saturation": (-9, 9),
            "look.Fade": (0, 9),
            "look.Clarity": (0, 9),
            "look.Sharpness": (0, 9),
            "look.SharpnessRange": (1, 5),
            "wb_ab": (-7, 7),
            "wb_gm": (-7, 7),
        }
        for key in CATALOG:
            if key.startswith("pp.ColorDepth"):
                ranges[key] = (-7, 7)
            if key in ranges:
                lo, hi = ranges[key]
                self.values[key] = {
                    "read": True,
                    "write": True,
                    "value": max(0, lo),
                    "allowed": list(range(lo, hi + 1)),
                }
        for key, value in {
            "format": "RAW+JPEG",
            "space": "sRGB",
            "hlg": "Off",
            "exposure_mode": "M",
            "white_balance": "KELVIN",
            "pp.Gamma": "Still",
            "look_base": "ST",
            "look.CustomLook": 1,
            "pp_slot": 1 if mode == "PP" else 0,
        }.items():
            self.values[key] = {
                "read": True,
                "write": False,
                "value": value,
                "allowed": [value],
            }
        self.values["iso"] = {
            "read": True,
            "write": False,
            "value": 100,
            "allowed": [100, 200],
        }
        self.values["kelvin"] = {
            "read": True,
            "write": False,
            "value": 5500,
            "allowed": [5500],
        }
        self.values["pp_slot"]["value"] = 1 if mode == "PP" else 0

    def observe(self):
        return {
            "origin": "SIMULATED",
            "camera_id": "SIMULATED-UNIT-1",
            "camera_model": "ILCE-7CM2",
            "firmware": "synthetic-v1",
            "static_ok": self.static_ok
            and all(
                self.values[k]["value"] == v and self.values[k]["read"]
                for k, v in {
                    "format": "RAW+JPEG",
                    "space": "sRGB",
                    "hlg": "Off",
                    "exposure_mode": "M",
                }.items()
            ),
            "mode": self.mode,
            "monochrome": self.monochrome,
            "properties": deepcopy(self.values),
        }

    def _set(self, key, value):
        self.events.append((key, value))
        if key != self.drop_write:
            self.values[key]["value"] = value

    def _capture(self, destination):
        y, x = np.mgrid[0:96, 0:128]
        linear = np.stack(
            (
                0.04 + 0.9 * x / 127,
                0.04 + 0.9 * y / 95,
                0.1 + 0.6 * ((x // 16 + y // 16) % 4) / 3,
            ),
            axis=-1,
        )
        if self.validation_scene:
            # A second composition with different radiance and colour distributions.
            linear = np.clip(linear[:, ::-1, [1, 2, 0]] * [0.88, 0.97, 0.91], 0, 1)
        if self.chart_scene:
            # Synthetic patch layout for testing detection; no physical reflectance claim.
            rgb_patches = np.random.default_rng(24).uniform(0.14, 0.82, (24, 3))
            rgb_patches[:2] = [[0.42, 0.30, 0.24], [0.70, 0.53, 0.43]]
            rgb_patches[-6:] = np.linspace(0.90, 0.17, 6)[:, None]
            linear = np.zeros((110, 150, 3))
            for i, patch in enumerate(rgb_patches):
                row, col = divmod(i, 6)
                linear[15 + row * 20 : 30 + row * 20, 15 + col * 20 : 30 + col * 20] = (
                    patch**2.2
                )
            if self.validation_scene:
                linear = np.roll(linear[::-1, ::-1], (2, 3), axis=(0, 1)) * 0.94
        rgb = linear ** (1 / 2.2)

        def value(key):
            return self.values[key]["value"]

        if self.mode == "PP":
            hue = np.arctan2(
                np.sqrt(3) * (rgb[..., 1] - rgb[..., 2]),
                2 * rgb[..., 0] - rgb[..., 1] - rgb[..., 2],
            )
            for i, axis in enumerate(
                ("Red", "Yellow", "Green", "Cyan", "Blue", "Magenta")
            ):
                depth = value("pp.ColorDepth" + axis)
                rgb *= (
                    1
                    - 0.012
                    * depth
                    * np.maximum(0, np.cos(hue - i * np.pi / 3))[..., None] ** 6
                )
            rgb += value("pp.BlackLevel") * 0.004 * (1 - rgb) ** 2
            rgb += (
                value("pp.ColorPhase")
                * 0.015
                * (np.roll(rgb, 1, -1) - np.roll(rgb, 2, -1))
            )
            saturation = value("pp.Saturation") / 32
        else:
            rgb = (rgb - 0.5) * (1 + 0.06 * value("look.Contrast")) + 0.5
            rgb += 0.015 * (
                value("look.Shadows") * (1 - rgb) ** 2
                + value("look.Highlights") * rgb**2
            )
            saturation = value("look.Saturation") / 9
        rgb *= np.array(
            [
                1 + 0.015 * value("wb_ab"),
                1 - 0.015 * value("wb_gm"),
                1 - 0.015 * value("wb_ab"),
            ]
        )
        gray = rgb @ np.array([0.2126, 0.7152, 0.0722])
        rgb = gray[..., None] + (1 + saturation) * (rgb - gray[..., None])
        np.save(destination / "SIMULATED-linear.npy", linear.astype("float32"))
        Image.fromarray(np.rint(255 * np.clip(rgb, 0, 1)).astype("uint8")).save(
            destination / "SIMULATED.jpg", quality=96
        )
        manifest = {
            "origin": "SIMULATED",
            "linear": "SIMULATED-linear.npy",
            "jpeg": "SIMULATED.jpg",
        }
        persist(destination / "capture.json", manifest)
        return manifest
