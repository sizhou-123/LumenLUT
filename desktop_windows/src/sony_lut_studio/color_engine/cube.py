"""Read single-table IRIDAS CUBE files. Tables are indexed [red, green, blue]."""

from dataclasses import dataclass
from itertools import product
from pathlib import Path

import numpy as np


@dataclass
class Cube:
    table: np.ndarray
    minimum: np.ndarray
    maximum: np.ndarray

    @classmethod
    def read(cls, path):
        fields = {}
        rows = []
        for line in Path(path).read_text(encoding="utf-8-sig").splitlines():
            line = line.partition("#")[0].strip()
            if not line:
                continue
            key, *values = line.split()
            if key in {
                "TITLE",
                "DOMAIN_MIN",
                "DOMAIN_MAX",
                "LUT_1D_SIZE",
                "LUT_3D_SIZE",
            }:
                if key in fields or rows:
                    raise ValueError(f"Repeated or misplaced header {key}")
                fields[key] = values
            else:
                rows.append(line)
        sizes = [k for k in fields if k.endswith("_SIZE")]
        if len(sizes) != 1 or len(fields[sizes[0]]) != 1:
            raise ValueError("Expected one LUT size")
        n = int(fields[sizes[0]][0])
        dim = 1 if sizes[0] == "LUT_1D_SIZE" else 3
        if n < 2 or len(rows) != n**dim:
            raise ValueError("Wrong LUT dimensions or row count")
        lo = np.asarray(fields.get("DOMAIN_MIN", [0] * 3), dtype=float)
        hi = np.asarray(fields.get("DOMAIN_MAX", [1] * 3), dtype=float)
        table = np.loadtxt(rows, comments=None)
        if table.shape != (n**dim, 3) or lo.shape != (3,) or hi.shape != (3,):
            raise ValueError("Expected RGB triples")
        if not all(np.isfinite(a).all() for a in (lo, hi, table)) or np.any(hi <= lo):
            raise ValueError("Invalid LUT domain or nonfinite values")
        if dim == 3:
            table = table.reshape(n, n, n, 3).transpose(2, 1, 0, 3)
        return cls(table, lo, hi)

    def apply(self, rgb, method="tetrahedral"):
        rgb = np.asarray(rgb, dtype=float)
        if rgb.shape[-1:] != (3,) or not np.isfinite(rgb).all():
            raise ValueError("Expected finite RGB triples")
        if method not in ("tetrahedral", "trilinear"):
            raise ValueError("Unknown interpolation")
        n = len(self.table)
        x = np.clip((rgb - self.minimum) / (self.maximum - self.minimum), 0, 1) * (
            n - 1
        )
        low = np.minimum(x.astype(int), n - 2)
        frac = x - low
        if self.table.ndim == 2:
            channels = np.arange(3)
            return (1 - frac) * self.table[low, channels] + frac * self.table[
                low + 1, channels
            ]

        def vertex(indices):
            return self.table[tuple(np.moveaxis(indices, -1, 0))]

        if method == "trilinear":
            result = np.zeros_like(x)
            for corner in product((0, 1), repeat=3):
                weight = np.prod(np.where(corner, frac, 1 - frac), axis=-1)
                result += weight[..., None] * vertex(low + corner)
            return result
        # Walk the four tetrahedron vertices in descending fractional order.
        order = np.argsort(-frac, axis=-1)
        edges = np.eye(3, dtype=int)[order]
        result = vertex(low).copy()
        previous = result.copy()
        for step in range(3):
            low = low + edges[..., step, :]
            current = vertex(low)
            weight = np.take_along_axis(frac, order[..., step : step + 1], axis=-1)
            result += weight * (current - previous)
            previous = current
        return result
