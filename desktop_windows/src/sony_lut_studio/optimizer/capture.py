"""Capture one matched observation via Phase 2 with restoration on every exit."""

from copy import deepcopy
from pathlib import Path

import numpy as np
from PIL import Image

from ..camera.control import SafetyError, manual, persist
from ..color_engine.comparison import jpeg_primary
from ..color_engine.spaces import encode, linear_xyz16, matrix, target_srgb
from ..color_engine.analysis import settings_for


PATHS = {
    "pp.Saturation": "parameters.saturation",
    "pp.ColorPhase": "parameters.color_phase",
    "pp.BlackLevel": "parameters.black_level",
    "pp.BlackGammaLevel": "parameters.black_gamma.level",
    "pp.KneeManualSet_Slope": "parameters.knee.slope",
    "pp.DetailLevel": "parameters.detail.level",
    "wb_ab": "white_balance.amber_blue",
    "wb_gm": "white_balance.green_magenta",
    **{
        "pp.ColorDepth" + name: "parameters.color_depth." + name[0]
        for name in ("Red", "Yellow", "Green", "Cyan", "Blue", "Magenta")
    },
    **{
        "look." + name: "parameters." + key
        for name, key in (
            ("Contrast", "contrast"),
            ("Highlights", "highlights"),
            ("Shadows", "shadows"),
            ("Fade", "fade"),
            ("Saturation", "saturation"),
            ("Clarity", "clarity"),
            ("Sharpness", "sharpness"),
            ("SharpnessRange", "sharpness_range"),
        )
    },
}


def digest(path):
    with Path(path).open("rb") as file:
        import hashlib

        return hashlib.file_digest(file, "sha256").hexdigest()


def file_info(path):
    return {"file_name": path.name, "sha256": digest(path)}


def live(state, key):
    prop = state["properties"].get(key, {})
    return prop.get("value") if prop.get("read") else None


def lock_state(camera, config):
    state = camera.observe()
    camera.guard(state)
    if state["mode"] != config["mode"]:
        raise SafetyError("Select the requested PP or Creative Look bank")
    hw = state["origin"] == "HARDWARE_VERIFIED"
    if hw and not (
        state.get("single_shot")
        and state.get("host_pair")
        and live(state, "focus_mode") == 1
        and live(state, "white_balance") == 256
        and live(state, "exposure_mode") == 1
        and config.get("fixed_setup_confirmed") is True
    ):
        raise SafetyError(
            "Require M, MF, fixed Kelvin WB, steady lighting, tripod and single RAW+JPEG host transfer"
        )
    if (
        hw
        and config["calibration_mode"] == "SCENE_APPROXIMATE"
        and set(config.get("geometry", {})) != {"raw", "jpeg"}
    ):
        raise SafetyError(
            "Confirm matched RAW and JPEG scene corners in full-resolution pixels"
        )
    iso = live(state, "iso")
    domains = [
        state["properties"]["iso"].get("allowed", []),
        *config.get("gamma_iso_ranges", []),
    ]
    if type(iso) is not int or iso <= 0 or not all(iso in values for values in domains):
        common = sorted(set.intersection(*(set(v) for v in domains)))
        raise SafetyError(
            f"Set a common fixed ISO for all candidate gamma ranges: {common}"
        )
    tracking = [
        "iso",
        "kelvin",
        "white_balance",
        "exposure_mode",
        "pp_slot",
        "pp.Gamma" if state["mode"] == "PP" else "look_base",
    ]
    if hw:
        tracking.extend(["shutter", "aperture", "focus_mode"])
    if any(live(state, k) is None for k in tracking):
        raise SafetyError("Unreadable exposure, WB or bank")
    return state, (camera.context(state), *(live(state, k) for k in tracking))


def settings_at(state, config, params):
    mode = state["mode"]
    if state["origin"] == "HARDWARE_VERIFIED":
        settings = deepcopy(config["confirmed_settings"])
        if settings["white_balance"].get("kelvin") != live(state, "kelvin"):
            raise SafetyError("Confirmed menu Kelvin differs from camera")
        if mode == "PP" and settings["slot"] != f"PP{live(state, 'pp_slot')}":
            raise SafetyError("Confirmed PP slot differs from camera")
        if settings["mode"] != mode:
            raise SafetyError("Confirmed menu settings belong to another mode")
    else:
        settings = settings_for(mode, {})
        settings["slot"] = "PP1" if mode == "PP" else "Custom Look 1"
        if mode == "CREATIVE_LOOK" and state["monochrome"]:
            settings["parameters"]["base_look"] = live(state, "look_base")
            settings["parameters"].pop("saturation", None)
    settings["static_capture"]["file_format"] = "RAW+JPEG"
    for key, value in params.items():
        names = PATHS[key].split(".")
        obj = settings
        for name in names[:-1]:
            obj = obj[name]
        mapping = config.get("menu_values", {}).get(key)
        if state["origin"] == "HARDWARE_VERIFIED" and mapping is None:
            raise SafetyError("Explicit SDK-to-menu mapping required for " + key)
        obj[names[-1]] = value if mapping is None else mapping[str(value)]
    return settings


def capture_at(camera, config, pinned, params, folder, guide):
    state, current = lock_state(camera, config)
    if current != pinned:
        raise SafetyError("Camera context or exposure changed")
    before = {k: live(state, k) for k in params}
    if any(v is None for v in before.values()):
        raise SafetyError("Cannot read starting values for restoration")
    result = camera.apply(params, temporary_capture=True)
    cards = result["manual"]
    manual_started = False
    try:
        if cards:
            if guide is None:
                raise SafetyError(f"Manual adjustments required: {cards}")
            manual_started = True
            persist(folder.parent / (folder.name + "-manual.json"), cards)
            if not guide(cards):
                raise SafetyError("Manual adjustment cancelled")
        state, current = lock_state(camera, config)
        if current != pinned or any(live(state, k) != v for k, v in params.items()):
            raise SafetyError("Candidate or exposure readback mismatch")
        manifest = camera.capture(folder)
        after, current = lock_state(camera, config)
        if current != pinned or any(live(after, k) != v for k, v in params.items()):
            raise SafetyError("Candidate or exposure changed during capture")
        if manifest["origin"] != state["origin"]:
            raise SafetyError("Capture provenance mismatch")
        return manifest
    finally:
        try:
            if manual_started:
                reset = [
                    manual(c["property"], before[c["property"]])
                    for c in cards
                    if live(camera.observe(), c["property"]) != before[c["property"]]
                ]
                if reset:
                    persist(folder.parent / (folder.name + "-restore.json"), reset)
                    if not guide(reset) or any(
                        live(camera.observe(), c["property"]) != c["target"]
                        for c in reset
                    ):
                        raise SafetyError(
                            "Manual restoration incomplete; see restore card"
                        )
        finally:
            if result["backup"]:
                camera.restore(result["backup"])


def read_frame(folder, manifest, cube, source, output, geometry):
    jpeg = folder / manifest["jpeg"]
    geometry = dict(geometry)
    if manifest["origin"] == "SIMULATED":
        raw = folder / manifest["linear"]
        xyz = np.load(raw) @ matrix("sRGB").T
        with Image.open(jpeg) as image:
            actual = np.asarray(image.convert("RGB")) / 255
        exposure = dict(shutter_seconds=0.01, aperture_f_number=4.0)
    else:
        raw = folder / manifest["raw"]
        if raw.stem.casefold() != jpeg.stem.casefold():
            raise SafetyError("Expected same-frame RAW and JPEG filenames")
        with Image.open(jpeg) as image:
            exif = image.getexif().get_ifd(0x8769)
            exposure = dict(
                iso=int(exif[34855]),
                shutter_seconds=float(exif[33434]),
                aperture_f_number=float(exif[33437]),
            )
        frames = []
        for name, read, scale in (
            ("raw", linear_xyz16, 65535),
            ("jpeg", jpeg_primary, 255),
        ):
            frame = read(raw if name == "raw" else jpeg)
            step = max(1, int(np.ceil(max(frame.shape[:2]) / 1024)))
            frames.append(frame[::step, ::step].astype(float) / scale)
            if name in geometry:
                points = np.asarray(geometry[name], dtype=float)
                if (
                    points.shape != (4, 2)
                    or np.any(points < 0)
                    or np.any(points > np.array(frame.shape[1::-1]) - 1)
                ):
                    raise ValueError("Four in-frame full-resolution corners required")
                geometry[name] = np.minimum(
                    points / step, np.array(frames[-1].shape[1::-1]) - 1
                )
            del frame
        xyz, actual = frames
    reference = np.clip(encode(xyz, "sRGB"), 0, 1)
    target = target_srgb(xyz, cube, source, output)
    return reference, target, actual, geometry, exposure, raw, jpeg
