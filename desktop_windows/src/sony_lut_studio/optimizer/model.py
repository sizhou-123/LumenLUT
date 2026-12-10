"""Append-only calibration samples and the version-one portable RBF predictor."""

from contextlib import closing
import json
import sqlite3
from uuid import uuid4

import numpy as np
from scipy.linalg import solve
from scipy.spatial.distance import cdist

from ..camera.control import now
from ..color_engine.spaces import delta_E_CIE2000


class SampleStore:
    def __init__(self, path):
        self.path = path
        with closing(sqlite3.connect(path)) as db, db:
            db.execute("""CREATE TABLE IF NOT EXISTS captures (
                id TEXT PRIMARY KEY, scope TEXT NOT NULL, inputs TEXT NOT NULL, session TEXT NOT NULL)""")
            db.execute("CREATE INDEX IF NOT EXISTS captures_scope ON captures(scope)")
            db.execute(
                "CREATE TABLE IF NOT EXISTS anchors(scope TEXT PRIMARY KEY, groups_json TEXT)"
            )

            db.execute("""CREATE TABLE IF NOT EXISTS receipts (
                id TEXT PRIMARY KEY, scope TEXT NOT NULL, details TEXT NOT NULL)""")

    def received(self, scope, details):
        capture_id = str(uuid4())
        with closing(sqlite3.connect(self.path)) as db, db:
            db.execute(
                "INSERT INTO receipts VALUES (?,?,?)",
                (capture_id, scope, json.dumps(details, allow_nan=False)),
            )
        return capture_id

    def anchor(self, scope, groups=None):
        with closing(sqlite3.connect(self.path)) as db, db:
            if groups is not None:
                db.execute(
                    "INSERT OR IGNORE INTO anchors VALUES (?,?)",
                    (scope, json.dumps(np.asarray(groups).tolist())),
                )
            row = db.execute(
                "SELECT groups_json FROM anchors WHERE scope=?", (scope,)
            ).fetchone()
            return np.array(json.loads(row[0])) if row else None

    def add(self, scope, inputs, session, contracts):
        contracts.validate("calibration_session", session)
        with closing(sqlite3.connect(self.path)) as db, db:
            db.execute(
                "INSERT INTO captures VALUES (?,?,?,?)",
                (
                    session["session_id"],
                    scope,
                    json.dumps(inputs),
                    json.dumps(session, allow_nan=False),
                ),
            )

    def rows(self, scope):
        with closing(sqlite3.connect(self.path)) as db:
            return [
                (json.loads(x), json.loads(s))
                for x, s in db.execute(
                    "SELECT inputs,session FROM captures WHERE scope=? ORDER BY rowid",
                    (scope,),
                )
            ]


def train(rows, contracts):
    keys = sorted(rows[0][0])
    session = rows[0][1]
    mode, origin = session["settings"]["mode"], session["origin"]
    ids = [p["sample_id"] for p in session["samples"]]
    vector, response = [], []
    for params, s in rows:
        if (
            sorted(params) != keys
            or s["settings"]["mode"] != mode
            or s["origin"] != origin
            or [p["sample_id"] for p in s["samples"]] != ids
        ):
            raise ValueError("Incompatible training cohort")
        vector.append([params[k] for k in keys])
        response.append([v for p in s["samples"] for v in p["jpeg_lab"]])
    x, y = np.array(vector, dtype=float), np.array(response)
    mean, scale = x.mean(axis=0), x.std(axis=0)
    scale[scale < 1e-8] = 1
    z = (x - mean) / scale
    gamma = 0.5 / max(1, len(keys))
    kernel = np.exp(-gamma * cdist(z, z, "sqeuclidean"))
    ridge = 1e-4
    inv = solve(kernel + ridge * np.eye(len(z)), np.eye(len(z)), assume_a="pos")
    bias = y.mean(axis=0)
    weights = inv @ (y - bias)
    # Leave-one-out residuals estimate prediction error at separated captures.
    variance = np.mean((weights / inv.diagonal()[:, None]) ** 2, axis=0)
    names = [f"{p}.{c}" for p in ids for c in "Lab"]
    model = dict(
        schema_version=1,
        model_version="1.0",
        model_id=str(uuid4()),
        trained_at=now(),
        camera_model=session["camera_model"],
        mode=mode,
        training_origin=origin,
        algorithm="GAUSSIAN_RBF_RIDGE",
        training_sample_count=len(rows),
        kernel_gamma=gamma,
        centers=z.tolist(),
        weights=weights.tolist(),
        features=[
            dict(
                name=k,
                mean=float(m),
                scale=float(s),
                minimum=float(lo),
                maximum=float(hi),
            )
            for k, m, s, lo, hi in zip(keys, mean, scale, x.min(axis=0), x.max(axis=0))
        ],
        outputs=[
            dict(name=n, bias=float(b), residual_variance=float(v))
            for n, b, v in zip(names, bias, variance)
        ],
    )
    contracts.validate("surrogate_model", model)
    return model


def predict(model, vectors):
    f = model["features"]
    x = np.atleast_2d(np.asarray(vectors, dtype=float))
    if x.shape[1] != len(f) or not np.isfinite(x).all():
        raise ValueError("Invalid predictor inputs")
    z = (x - [v["mean"] for v in f]) / [v["scale"] for v in f]
    dist = cdist(z, model["centers"], "sqeuclidean")
    kernels = np.exp(-model["kernel_gamma"] * dist)
    outputs = model["outputs"]
    y = kernels @ model["weights"] + [v["bias"] for v in outputs]
    ood = ((x < [v["minimum"] for v in f]) | (x > [v["maximum"] for v in f])).any(
        axis=1
    )
    away = 1 - kernels.max(axis=1)
    variance = [v["residual_variance"] for v in outputs] + away[:, None] * (
        1 + np.var(model["weights"], axis=0)
    )
    return y, variance, ood


def estimate(model, params, target):
    y, var, ood = predict(model, [[params[f["name"]] for f in model["features"]]])
    return dict(
        predicted_mean_de00=float(delta_E_CIE2000(target, y.reshape(-1, 3)).mean()),
        mean_lab_variance=float(var.mean()),
        out_of_domain=bool(ood[0]),
        needs_more_samples=bool(ood[0] or model["training_sample_count"] < 3),
    )
