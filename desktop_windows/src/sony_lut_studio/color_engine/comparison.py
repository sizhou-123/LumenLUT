"""Evaluate user-matched rectangular regions in a same-frame sRGB JPEG."""

import numpy as np
from PIL import Image, ImageOps

from .spaces import decode, lab, loss, delta_E_CIE2000


def region(array, box):
    if len(box) != 4 or any(type(v) is not int for v in box):
        raise ValueError("ROI requires four integers")
    x, y, w, h = box
    if (
        min(x, y) < 0
        or min(w, h) < 1
        or x + w > array.shape[1]
        or y + h > array.shape[0]
    ):
        raise ValueError("ROI outside image")
    return array[y : y + h, x : x + w]


def jpeg_primary(jpeg_file):
    with Image.open(jpeg_file) as image:
        image.seek(0)
        exif = image.getexif()
        color_space = exif.get_ifd(0x8769).get(0xA001, exif.get(0xA001))
        if image.format not in ("JPEG", "MPO") or color_space != 1:
            raise ValueError("Expected JPEG with explicit sRGB EXIF ColorSpace")
        return np.asarray(ImageOps.exif_transpose(image).convert("RGB"))


def compare_regions(target_file, jpeg_file, rois):
    target = np.load(target_file, mmap_mode="r")
    pixels = jpeg_primary(jpeg_file)
    targets, actuals, labels = [], [], []
    if not isinstance(rois, list) or not rois:
        raise ValueError("Provide matched ROIs")
    for pair in rois:
        label = pair["class"]
        if label not in ("SKIN", "NEUTRAL", "OTHER"):
            raise ValueError("Unknown ROI class")
        targets.append(np.median(region(target, pair["target"]), axis=(0, 1)))
        rgb = np.median(region(pixels, pair["jpeg"]), axis=(0, 1)) / 255
        actuals.append(lab(decode(rgb, "sRGB")))
        labels.append(label)
    a, b = np.array(targets), np.array(actuals)
    labels = np.array(labels)
    gray = labels == "NEUTRAL"
    return {
        "alignment": "USER_MATCHED_ROIS",
        "sample_count": len(a),
        "de00_per_roi": delta_E_CIE2000(a, b).tolist(),
        "neutral_lightness_bias": float(np.mean(b[gray, 0] - a[gray, 0]))
        if gray.any()
        else None,
        "weighted_loss": loss(a, b, labels == "SKIN", gray),
    }
