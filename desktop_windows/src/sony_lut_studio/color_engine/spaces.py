"""D65, relative XYZ (Y white = 1). RGB values are normalized full-range."""

import numpy as np
from colour import RGB_COLOURSPACES
from colour.difference import delta_E_CIE2000
from colour.models import (
    cctf_decoding,
    cctf_encoding,
    log_encoding_SLog3,
    log_decoding_SLog3,
    log_encoding_ARRILogC3,
    log_decoding_ARRILogC3,
    log_encoding_ARRILogC4,
    log_decoding_ARRILogC4,
    oetf_BT709,
    oetf_inverse_BT709,
)


SPACES = {
    "sRGB": ("sRGB", cctf_encoding, cctf_decoding),
    'Rec.709/Gamma2.4': ('ITU-R BT.709', lambda x: np.maximum(x, 0) ** (1 / 2.4), lambda x: np.maximum(x, 0) ** 2.4),
    "Rec.709": ("ITU-R BT.709", oetf_BT709, oetf_inverse_BT709),
    "S-Log3/S-Gamut3.Cine": ("S-Gamut3.Cine", log_encoding_SLog3, log_decoding_SLog3),
    "ARRI LogC3/AWG3": (
        "ARRI Wide Gamut 3",
        log_encoding_ARRILogC3,
        log_decoding_ARRILogC3,
    ),
    "ARRI LogC4/AWG4": (
        "ARRI Wide Gamut 4",
        log_encoding_ARRILogC4,
        log_decoding_ARRILogC4,
    ),
}


def matrix(space):
    primaries = RGB_COLOURSPACES[SPACES[space][0]]
    return primaries.matrix_RGB_to_XYZ


def encode(xyz, space):
    return SPACES[space][1](np.asarray(xyz) @ np.linalg.inv(matrix(space)).T)


def decode(rgb, space):
    return SPACES[space][2](rgb) @ matrix(space).T


def lab(xyz):
    ratio = np.asarray(xyz) / [0.95047, 1, 1.08883]
    d = 6 / 29
    f = np.where(ratio > d**3, np.cbrt(ratio), ratio / (3 * d * d) + 4 / 29)
    x, y, z = np.moveaxis(f, -1, 0)
    return np.stack((116 * y - 16, 500 * (x - y), 200 * (y - z)), axis=-1)


def target_srgb(xyz, cube, source, output):
    rgb = cube.apply(encode(xyz, source))
    if output != "sRGB":
        rgb = encode(decode(rgb, output), "sRGB")
    return np.clip(rgb, 0, 1)


def loss(target, actual, skin=None, gray=None, weights=(1, 0.5, 1.8, 1.2, 0.6)):
    a, b = np.asarray(target), np.asarray(actual)
    if a.shape != b.shape or a.shape[-1:] != (3,) or not a.size:
        raise ValueError("Expected matched nonempty Lab arrays")
    if not np.isfinite(a).all() or not np.isfinite(b).all():
        raise ValueError("Nonfinite Lab")
    errors = delta_E_CIE2000(a, b)

    def subset(mask):
        if mask is None:
            return 0.0
        mask = np.asarray(mask)
        if mask.dtype != bool or mask.shape != errors.shape:
            raise ValueError("Expected matching boolean region mask")
        return errors[mask].mean() if mask.any() else 0.0

    terms = [
        errors.mean(),
        np.percentile(errors, 95),
        subset(skin),
        subset(gray),
        np.sqrt(np.mean((a[..., 0] - b[..., 0]) ** 2)),
    ]
    if (
        np.shape(weights) != (5,)
        or not np.isfinite(weights).all()
        or np.any(np.asarray(weights) < 0)
    ):
        raise ValueError("Expected five nonnegative finite weights")
    return float(np.dot(weights, terms))


def linear_xyz16(path):
    import rawpy

    with rawpy.imread(str(path)) as raw:
        return raw.postprocess(
            demosaic_algorithm=rawpy.DemosaicAlgorithm.AHD,
            output_color=rawpy.ColorSpace.XYZ,
            output_bps=16,
            gamma=(1, 1),
            use_camera_wb=True,
            use_auto_wb=False,
            no_auto_bright=True,
            adjust_maximum_thr=0,
        )


def render_arw(path, cube, source, output, destination, ev=0.0, gray_roi=None):
    from PIL import Image

    if not np.isfinite(ev) or abs(ev) > 16:
        raise ValueError("Invalid exposure normalization")
    data = linear_xyz16(path)
    scale = 2.0**ev / 65535
    if gray_roi is not None:
        x, y, w, h = gray_roi
        if (
            min(x, y) < 0
            or min(w, h) < 1
            or x + w > data.shape[1]
            or y + h > data.shape[0]
        ):
            raise ValueError("Gray ROI outside RAW")
        anchor = np.median(data[y : y + h, x : x + w, 1])
        if anchor <= 0 or anchor >= 65535:
            raise ValueError("Gray anchor clipped")
        scale = 0.18 * 2.0**ev / anchor
    shape = data.shape
    srgb = np.empty(shape, dtype=np.uint8)
    labs = np.lib.format.open_memmap(
        destination / "target_lab.npy", mode="w+", dtype="float32", shape=shape
    )
    for row in range(0, shape[0], 48):
        band = slice(row, row + 48)
        rgb = target_srgb(data[band] * scale, cube, source, output)
        labs[band] = lab(decode(rgb, "sRGB"))
        srgb[band] = np.rint(rgb * 255).astype(np.uint8)
    labs.flush()
    Image.fromarray(srgb).save(destination / "target_srgb.png")
    return {
        "white_balance": "AS_SHOT",
        "exposure_ev": ev,
        "gray_roi": gray_roi,
        "linear_xyz_scale": float(scale),
        "size": [shape[1], shape[0]],
    }
