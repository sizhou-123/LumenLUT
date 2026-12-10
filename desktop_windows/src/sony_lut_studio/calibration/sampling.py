"""Canonical chart coordinates and fixed, scene-specific natural-colour clusters."""

import numpy as np
from scipy import ndimage
from scipy.cluster.vq import kmeans2
from scipy.optimize import linear_sum_assignment
from scipy.spatial.distance import cdist
from scipy.stats import wasserstein_distance

from ..color_engine.spaces import decode, lab, loss, delta_E_CIE2000


class ClippedCluster(ValueError):
    """A candidate left a fixed reference cluster with no measurable pixels."""


def warp(image, corners, width, height):
    """Sample inside TL, TR, BR, BL pixel corners using a projective transform."""
    points = np.asarray(corners, dtype=float)
    h, w = image.shape[:2]
    if (
        points.shape != (4, 2)
        or not np.isfinite(points).all()
        or np.any((points < 0) | (points > [w - 1, h - 1]))
    ):
        raise ValueError("Four in-frame pixel corners required")
    edges = np.roll(points, -1, axis=0) - points
    cross = edges[:, 0] * np.roll(edges[:, 1], -1) - edges[:, 1] * np.roll(
        edges[:, 0], -1
    )
    if np.any(cross <= 0):
        raise ValueError("Corners must form a clockwise convex quadrilateral")
    rows = []
    for (u, v), (x, y) in zip([(0, 0), (1, 0), (1, 1), (0, 1)], points):
        rows.extend(
            ([u, v, 1, 0, 0, 0, -u * x, -v * x], [0, 0, 0, u, v, 1, -u * y, -v * y])
        )
    transform = np.append(np.linalg.solve(rows, points.ravel()), 1).reshape(3, 3)
    v, u = np.mgrid[:height, :width]
    xy = transform @ np.stack(
        ((u.ravel() + 0.5) / width, (v.ravel() + 0.5) / height, np.ones(u.size))
    )
    coords = (xy[1] / xy[2], xy[0] / xy[2])
    return np.stack(
        [ndimage.map_coordinates(image[..., c], coords, order=1) for c in range(3)],
        axis=-1,
    ).reshape(height, width, 3)


def chart_corners(rgb):
    """Find a regular 6 x 4 grid of flat patch interiors on a dark surround."""
    step = max(1, int(np.ceil(max(rgb.shape[:2]) / 800)))
    small = np.asarray(rgb[::step, ::step], dtype=float)
    gradient = np.max(
        ndimage.maximum_filter(small, (3, 3, 1))
        - ndimage.minimum_filter(small, (3, 3, 1)),
        axis=2,
    )
    components, _ = ndimage.label((gradient < 0.08) & (small.max(axis=2) > 0.08))
    centers = []
    areas = []
    for i, box in enumerate(ndimage.find_objects(components), start=1):
        if box is None:
            continue
        mask = components[box] == i
        h, w = mask.shape
        if min(h, w) >= 3 and 0.45 < w / h < 2.3 and mask.mean() > 0.60:
            y, x = ndimage.center_of_mass(mask)
            centers.append([x + box[1].start, y + box[0].start])
            areas.append(mask.sum())
    pts = np.asarray(centers)
    for size in sorted(areas, reverse=True):
        p = pts[(np.asarray(areas) > size * 0.46) & (np.asarray(areas) < size * 1.8)]
        if len(p) != 24:
            continue
        sums, diffs = p.sum(axis=1), p[:, 0] - p[:, 1]
        tl, tr, br, bl = p[
            [sums.argmin(), diffs.argmax(), sums.argmax(), diffs.argmin()]
        ]
        dx, dy = (tr - tl + br - bl) / 10, (bl - tl + br - tr) / 6
        grid = np.array([tl + c * dx + r * dy for r in range(4) for c in range(6)])
        d = cdist(grid, p)
        a, b = linear_sum_assignment(d)
        if d[a, b].max() > 0.32 * min(np.linalg.norm(dx), np.linalg.norm(dy)):
            continue
        corners = (
            np.array(
                [
                    tl - (dx + dy) / 2,
                    tr + (dx - dy) / 2,
                    br + (dx + dy) / 2,
                    bl + (-dx + dy) / 2,
                ]
            )
            * step
        )
        corners = np.clip(corners, 0, np.array(rgb.shape[1::-1]) - 1)
        samples = patch_rgb(rgb, corners)
        for order in (np.arange(4), np.array([2, 3, 0, 1])):
            patches = samples if order[0] == 0 else samples[::-1]
            grays = patches[-6:]
            if np.median(np.ptp(grays, axis=1)) < 0.18 and np.all(
                np.diff(grays.mean(axis=1)) < -0.012
            ):
                return corners[order]
    raise ValueError(
        "Chart not confidently detected; supply four corners in patch order"
    )


def patch_rgb(image, corners):
    grid = (
        warp(image, corners, 72, 48).reshape(4, 12, 6, 12, 3).transpose(0, 2, 1, 3, 4)
    )
    patches = grid[:, :, 3:9, 3:9].reshape(24, -1, 3)
    result = []
    for patch in patches:
        # Trim the brightest tail (specular reflections) before taking the median.
        keep = patch.mean(axis=1) <= np.percentile(patch.mean(axis=1), 85)
        result.append(np.median(patch[keep], axis=0))
    return np.array(result)


def cluster_map(reference):
    flat = reference.reshape(-1, 3)
    valid = (flat.max(axis=1) >= 5 / 255) & (flat.max(axis=1) <= 250 / 255)
    rgb = flat[valid]
    if len(np.unique(np.round(rgb, 3), axis=0)) < 32:
        raise ValueError("Scene requires at least 32 distinct usable colours")
    _, labels = kmeans2(
        lab(decode(rgb, "sRGB")), 32, iter=18, minit="++", rng=np.random.default_rng(31)
    )
    groups = np.full(len(flat), -1, dtype=int)
    groups[valid] = labels
    return groups


def measure(target, actual, reference, mode, geometry, groups=None):
    if mode == "COLORCHECKER_24":
        a = geometry.get("raw")
        b = geometry.get("jpeg")
        t = patch_rgb(target, chart_corners(reference) if a is None else a)
        j = patch_rgb(actual, chart_corners(actual) if b is None else b)
        classes = ["SKIN"] * 2 + ["OTHER"] * 16 + ["NEUTRAL"] * 6
        weights = np.ones(24)
        emd = None
    elif mode == "SCENE_APPROXIMATE":

        def aligned(image, corners):
            h, w = image.shape[:2]
            if corners is None:
                if target.shape != actual.shape:
                    raise ValueError(
                        "Different framing: supply matched RAW and JPEG corners"
                    )
                corners = [(0, 0), (w - 1, 0), (w - 1, h - 1), (0, h - 1)]
            return warp(image, corners, 96, 72)

        if bool("raw" in geometry) != bool("jpeg" in geometry):
            raise ValueError("Both matched quadrilaterals are required")
        base = aligned(reference, geometry.get("raw"))
        groups = cluster_map(base) if groups is None else np.asarray(groups)
        ref, frame = [
            aligned(im, geometry.get(k)).reshape(-1, 3)
            for im, k in ((target, "raw"), (actual, "jpeg"))
        ]
        keep = np.ones(len(ref), dtype=bool)
        for arr in (ref, frame):
            peak = arr.max(axis=1)
            keep &= (peak >= 5 / 255) & (peak <= 250 / 255)
        t, j, classes, weights = [], [], [], []
        for i in range(32):
            valid = (groups == i) & keep
            if not valid.any():
                raise ClippedCluster(
                    "Empty or fully clipped colour cluster; adjust scene/exposure"
                )
            t.append(np.median(ref[valid], axis=0))
            j.append(np.median(frame[valid], axis=0))
            weights.append(int(valid.sum()))
            L, a, b = lab(decode(np.median(base.reshape(-1, 3)[valid], axis=0), "sRGB"))
            classes.append(
                "NEUTRAL"
                if np.hypot(a, b) < 12
                else "SKIN"
                if 20 < L < 90 and 5 < a < 35 and 5 < b < 40
                else "OTHER"
            )
        valid = keep & (groups >= 0)
        emd = float(
            wasserstein_distance(
                lab(decode(ref[valid], "sRGB"))[:, 0],
                lab(decode(frame[valid], "sRGB"))[:, 0],
            )
        )
    else:
        raise ValueError("Unknown calibration mode")
    t, j = (lab(decode(np.asarray(v), "sRGB")) for v in (t, j))
    weights = np.asarray(weights, dtype=float)
    metric = metrics(t, j, classes)
    objective = loss(t, j, np.array(classes) == "SKIN", np.array(classes) == "NEUTRAL")
    if emd is not None:
        objective += (
            np.average(delta_E_CIE2000(t, j), weights=weights)
            - metric["delta_e00_mean"]
            + emd
        )
    return dict(
        target=t.tolist(),
        actual=j.tolist(),
        classes=classes,
        weights=weights.tolist(),
        metrics=metric,
        loss=float(objective),
        lightness_emd=emd,
    ), groups


def metrics(target, actual, classes):
    t, j = np.asarray(target), np.asarray(actual)
    de = delta_E_CIE2000(t, j)
    result = dict(
        delta_e00_mean=float(de.mean()),
        delta_e00_p95=float(np.percentile(de, 95)),
        l_star_rmse=float(np.mean((t[:, 0] - j[:, 0]) ** 2) ** 0.5),
    )
    for label, key in (("SKIN", "skin"), ("NEUTRAL", "gray")):
        mask = np.array(classes) == label
        if mask.any():
            result[f"delta_e00_{key}_mean"] = float(de[mask].mean())
    return result
