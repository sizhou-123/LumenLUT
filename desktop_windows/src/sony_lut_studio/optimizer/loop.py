"""Optuna ask/tell loop for one fixed bank, exposure and calibration scene."""

import json
from hashlib import sha256
from pathlib import Path
from uuid import uuid4

import numpy as np
import optuna
from scipy.linalg import cho_factor, cho_solve
from scipy.optimize import minimize
from scipy.spatial.distance import cdist
from scipy.stats import norm, qmc

from ..calibration.sampling import ClippedCluster, measure
from ..camera.control import SafetyError, now, persist
from ..color_engine.analysis import analyze
from ..color_engine.cube import Cube
from ..color_engine.spaces import delta_E_CIE2000
from .capture import (
    PATHS,
    capture_at,
    digest,
    file_info,
    live,
    lock_state,
    read_frame,
    settings_at,
)
from .model import estimate, predict, train


def search_space(state, config):
    result = {}
    for key, requested in sorted(config["domains"].items()):
        if (
            key not in PATHS
            or key.startswith("pp.")
            and state["mode"] != "PP"
            or key.startswith("look.")
            and state["mode"] != "CREATIVE_LOOK"
        ):
            raise SafetyError("Parameter outside active mode: " + key)
        if key == "look.Saturation" and state["monochrome"]:
            continue
        if not requested or any(type(v) is not int for v in requested):
            raise ValueError("Expected integer SDK values")
        prop = state["properties"].get(key, {})
        allowed = prop.get("allowed") or requested
        values = sorted(set(requested).intersection(allowed))
        if not values or live(state, key) not in values:
            raise SafetyError(
                "Requested domain must include the current readable value: " + key
            )
        result[key] = values
    if not result:
        raise ValueError("No active calibration parameters")
    return result


def design(space, count, seed):
    points = qmc.LatinHypercube(len(space), seed=seed).random(count)
    return [
        {k: values[int(u * len(values))] for (k, values), u in zip(space.items(), row)}
        for row in points
    ]


def cohort(state, pinned, config, space):
    fixed = {
        k: live(state, k)
        for k in PATHS
        if k not in space and live(state, k) is not None
    }
    data = [
        pinned,
        config["environment"],
        config["calibration_mode"],
        config.get("geometry", {}),
        sorted(space),
        fixed,
        config.get("confirmed_settings"),
        config.get("menu_values"),
        state["origin"],
        "spatial-samples-v1",
    ]
    return sha256(json.dumps(data, sort_keys=True).encode()).hexdigest()


def acquisition(options, history, best, space):
    """Expected improvement from a scalar GP fitted to current-LUT observations."""
    keys = list(space)
    scale = np.array([max(1, max(v) - min(v)) for v in space.values()])

    def scaled(rows):
        return np.array([[r[k] for k in keys] for r in rows]) / scale

    x = scaled([h["params"] for h in history])
    y = np.array([h["loss"] for h in history])
    z = scaled(options)
    kernel = np.exp(-2 * cdist(x, x, "sqeuclidean"))
    chol = np.linalg.cholesky(kernel + 1e-5 * np.eye(len(x)))
    k = np.exp(-2 * cdist(x, z, "sqeuclidean"))
    projected = np.linalg.solve(chol, k)
    mu = y.mean() + projected.T @ np.linalg.solve(chol, y - y.mean())
    sd = max(0.1, y.std()) * np.sqrt(np.maximum(1e-9, 1 - (projected**2).sum(axis=0)))
    imp = best - mu
    ei = imp * norm.cdf(imp / sd) + sd * norm.pdf(imp / sd)
    return options[int(np.argmax(ei))]


def candidates(space, history, seed):
    best = min(history, key=lambda h: h["loss"])["params"]
    pool = design(space, 256, seed)
    for key, values in space.items():
        pool.extend([{**best, key: v} for v in values])
    if len(space) > 10 and len(history) >= 12:
        # Automatic relevance determination on standardized, observed controls.
        x = np.array([[h["params"][k] for k in space] for h in history], dtype=float)
        y = np.array([h["loss"] for h in history])
        z = (x - x.mean(axis=0)) / np.maximum(1e-6, x.std(axis=0))
        delta = (z[:, None, :] - z[None, :, :]) ** 2
        yn = (y - y.mean()) / max(y.std(), 1e-8)

        def evidence(log_length):
            distances = delta * np.exp(-2 * log_length)
            k = np.exp(-0.5 * distances.sum(axis=2))
            factor = cho_factor(k + 0.02 * np.eye(len(x)), lower=True)
            alpha = cho_solve(factor, yn)
            score = 0.5 * yn @ alpha + np.log(np.diag(factor[0])).sum()
            grad_kernel = cho_solve(factor, np.eye(len(x))) - np.outer(alpha, alpha)
            gradient = 0.5 * np.einsum("ij,ij,ijd->d", grad_kernel, k, distances)
            return score + 0.1 * (log_length @ log_length), gradient + 0.2 * log_length

        fit = minimize(
            evidence,
            np.zeros(len(space)),
            jac=True,
            method="L-BFGS-B",
            bounds=[(-2, 3)] * len(space),
            options={"maxiter": 60},
        )
        frozen = [list(space)[i] for i in np.argsort(fit.x)[10:]]
        for row in pool:
            row.update({k: best[k] for k in frozen})
    used = {tuple(h["params"][k] for k in space) for h in history}
    unique = {tuple(r[k] for k in space): r for r in pool}
    return [r for vector, r in unique.items() if vector not in used]


def run(camera, store, config, lut, directory, *, guide=None, change_scene=None):
    state, pinned = lock_state(camera, config)
    space = search_space(state, config)
    budget = config.get("budget", 25)
    if type(budget) is not int or not 2 <= budget <= 35:
        raise ValueError("Budget must be 2 to 35 search frames")
    validation = config.get("validation_environment")
    if (
        not validation
        or validation["scene_label"] == config["environment"]["scene_label"]
        or change_scene is None
    ):
        raise ValueError(
            "A distinct validation scene and a scene-change callback are required"
        )
    if (
        state["origin"] == "HARDWARE_VERIFIED"
        and config["calibration_mode"] == "SCENE_APPROXIMATE"
    ):
        if set(config.get("validation_geometry", {})) != {"raw", "jpeg"}:
            raise SafetyError(
                "Provide matched full-resolution corners for the validation scene"
            )
    start = {k: live(state, k) for k in space}
    scope = cohort(state, pinned, config, space)
    rows = store.rows(scope)
    old_model = train(rows, camera.contracts) if len(rows) >= 3 else None
    source, output = (config.get(k, "sRGB") for k in ("input_space", "output_space"))
    cube = Cube.read(lut)
    lut_info = dict(
        name=Path(lut).name, sha256=digest(lut), input_space=source, output_space=output
    )
    directory = Path(directory)
    directory.mkdir(parents=True, exist_ok=False)
    theory = analyze(cube, source, output)
    persist(directory / "offline-analysis.json", theory)
    mode = config["calibration_mode"]
    history = []
    rejected = []

    def shot(params, name, conf, group_key):
        folder = directory / name
        settings = settings_at(state, conf, params)
        # Validate menu mapping before issuing a shutter command.
        recipe = dict(
            schema_version=1,
            recipe_id="preflight",
            name="preflight",
            created_at=now(),
            camera_model="ILCE-7CM2",
            settings=settings,
            source_lut=lut_info,
            lighting_tags=conf["environment"]["lighting_tags"],
            calibration={"mode": "NONE", "origin": "OFFLINE"},
        )
        camera.contracts.validate("recipe", recipe)
        manifest = capture_at(camera, conf, pinned, params, folder, guide)
        capture_id = store.received(
            group_key,
            dict(
                origin=state["origin"],
                captured_at=now(),
                files=manifest,
                folder=str(folder.resolve()),
                parameters=params,
                environment=conf["environment"],
                iso=live(state, "iso"),
                source_lut=lut_info,
                mode=state["mode"],
            ),
        )
        base, target, actual, geo, exp, raw, jpeg = read_frame(
            folder, manifest, cube, source, output, conf.get("geometry", {})
        )
        iso = live(state, "iso")
        if state["origin"] == "HARDWARE_VERIFIED":
            shutter = live(state, "shutter")
            denom = shutter & 0xFFFF
            if (
                not denom
                or not np.isclose(
                    exp["shutter_seconds"], (shutter >> 16) / denom, rtol=0.015
                )
                or not np.isclose(
                    exp["aperture_f_number"], live(state, "aperture") / 100, atol=0.06
                )
            ):
                raise SafetyError(
                    "File EXIF exposure differs from the locked shutter or aperture"
                )
        if exp.setdefault("iso", iso) != iso:
            raise SafetyError("File EXIF ISO differs from locked ISO")
        group = store.anchor(group_key) if mode == "SCENE_APPROXIMATE" else None
        m, new_group = measure(target, actual, base, mode, geo, group)
        if group is None and new_group is not None:
            winner = store.anchor(group_key, new_group)
            if not np.array_equal(winner, new_group):
                m, _ = measure(target, actual, base, mode, geo, winner)
        session = dict(
            schema_version=1,
            session_id=capture_id,
            captured_at=now(),
            camera_model=state["camera_model"],
            firmware=state["firmware"],
            origin=state["origin"],
            calibration_mode=mode,
            confidence="LOW" if mode == "SCENE_APPROXIMATE" else "HIGH",
            source_lut=lut_info,
            settings=settings,
            actual_exposure=exp,
            environment=conf["environment"],
            raw=file_info(raw),
            jpeg=file_info(jpeg),
            lab_reference_white="D65",
            metrics=m["metrics"],
            samples=[
                dict(
                    sample_id=f"patch-{i:02d}",
                    target_lab=t,
                    jpeg_lab=a,
                    **{"class": c},
                    weight=w,
                )
                for i, (t, a, c, w) in enumerate(
                    zip(m["target"], m["actual"], m["classes"], m["weights"])
                )
            ],
        )
        store.add(group_key, params, session, camera.contracts)
        persist(folder / "calibration_session.v1.json", session)
        return dict(
            params=params,
            loss=m["loss"],
            lightness_emd=m["lightness_emd"],
            metrics=m["metrics"],
            session_id=session["session_id"],
            frame=name,
            actual_exposure=exp,
        ), m["target"]

    seed = config.get("seed", 19)
    cold = design(space, 12, seed)
    controls = theory["models"][state["mode"]]["controls"]
    initial = {}
    for key, values in space.items():
        name = PATHS[key].split(".")[-1]
        if "color_depth" in PATHS[key]:
            name = "depth_" + name
        elif key == "pp.BlackGammaLevel":
            name = "black_gamma"
        menu_map = config.get("menu_values", {}).get(key, {str(v): v for v in values})
        wanted = controls.get(name, menu_map[str(start[key])])
        initial[key] = min(values, key=lambda v: abs(menu_map[str(v)] - wanted))
    # The theoretical fit is an additional candidate after the space-filling design.
    cold.append(initial)
    history_target = None
    warm_top = []
    study = optuna.create_study(
        direction="minimize", sampler=optuna.samplers.TPESampler(seed=seed)
    )
    stagnant = 0
    for index in range(budget):
        if index == 0:
            proposal = start
        else:
            seen = {tuple(h["params"].items()) for h in history + rejected}
            pool = [
                r
                for r in candidates(space, history, seed + index)
                if tuple(r.items()) not in seen
            ]
            if len(space) <= 10 or len(history) < 12:
                prior = [r for r, _ in rows if all(r[k] in v for k, v in space.items())]
                pool.extend(
                    r for r in cold + warm_top + prior if tuple(r.items()) not in seen
                )
            if not pool:
                break
            pool_keys = {tuple(r.items()) for r in pool}
            if old_model and index == 1:
                inputs = [[r[f["name"]] for f in old_model["features"]] for r in pool]
                y, var, ood = predict(old_model, inputs)
                de = delta_E_CIE2000(
                    np.asarray(history_target)[None, :, :], y.reshape(len(pool), -1, 3)
                ).mean(axis=1)
                rank = np.argsort(
                    de + 0.1 * np.sqrt(var.mean(axis=1)) + ood.astype(float)
                )
                warm_top = [pool[i] for i in rank[:3]]
            warm_top = [r for r in warm_top if tuple(r.items()) in pool_keys]
            if warm_top:
                proposal = warm_top.pop(0)
            elif not old_model and index <= 13:
                proposal = next(
                    (r for r in cold if tuple(r.items()) in pool_keys), pool[0]
                )
            else:
                proposal = acquisition(
                    pool, history, min(h["loss"] for h in history), space
                )
        study.enqueue_trial(proposal)
        trial = study.ask()
        params = {k: trial.suggest_categorical(k, v) for k, v in space.items()}
        try:
            frame, history_target = shot(
                params, f"frame-{index + 1:02d}", config, scope
            )
        except ClippedCluster as exc:
            study.tell(trial, state=optuna.trial.TrialState.FAIL)
            rejected.append(
                dict(frame=f"frame-{index + 1:02d}", params=params, reason=str(exc))
            )
            persist(directory / "rejected-frames.json", rejected)
            if not history:
                raise
            continue
        study.tell(trial, frame["loss"])
        previous = min((h["loss"] for h in history), default=float("inf"))
        stagnant = stagnant + 1 if frame["loss"] >= previous - 0.01 else 0
        history.append(frame)
        persist(
            directory / "progress.json", {"origin": state["origin"], "history": history}
        )
        best = min(history, key=lambda h: h["loss"])
        if best["metrics"]["delta_e00_mean"] <= config.get("stop_de00", 1.0) or (
            index >= 14 and stagnant >= 6
        ):
            break
    best = min(history, key=lambda h: h["loss"])
    model = train(store.rows(scope), camera.contracts)
    persist(directory / "surrogate_model.v1.json", model)
    if not change_scene(validation):
        raise SafetyError("Validation scene not confirmed; samples and model retained")
    val_conf = {
        **config,
        "environment": validation,
        "geometry": config.get("validation_geometry", {}),
    }
    val, _ = shot(
        best["params"], "validation", val_conf, cohort(state, pinned, val_conf, space)
    )
    recipe = dict(
        schema_version=1,
        camera_model=state["camera_model"],
        recipe_id=str(uuid4()),
        created_at=now(),
        name=f"{lut_info['name']} {state['mode']}",
        source_lut=lut_info,
        settings=settings_at(state, config, best["params"]),
        lighting_tags=validation["lighting_tags"],
        calibration=dict(
            mode=mode,
            origin=state["origin"],
            session_id=val["session_id"],
            metrics=val["metrics"],
        ),
    )
    camera.contracts.validate("recipe", recipe)
    persist(directory / "recipe.v1.json", recipe)
    report = dict(
        origin=state["origin"],
        mode=state["mode"],
        source_lut=lut_info,
        calibration_mode=mode,
        confidence="LOW" if mode == "SCENE_APPROXIMATE" else "HIGH",
        environment=config["environment"],
        validation_environment=validation,
        actual_iso=live(state, "iso"),
        camera_model=state["camera_model"],
        camera_key=sha256(state["camera_id"].encode()).hexdigest(),
        firmware=state["firmware"],
        geometry=config.get("geometry", {}),
        validation_geometry=config.get("validation_geometry", {}),
        history=history,
        best=best,
        validation=val,
        previous_samples=len(rows),
        rejected_frames=rejected,
        search_frames=len(history) + len(rejected),
        total_frames=len(history) + len(rejected) + 1,
        prediction=estimate(model, best["params"], history_target),
    )
    persist(directory / "report.json", report)
    return report


def compare(reports):
    groups = {}
    for r in reports:
        key = json.dumps(
            [
                r[k]
                for k in (
                    "source_lut",
                    "origin",
                    "calibration_mode",
                    "environment",
                    "validation_environment",
                    "actual_iso",
                    "camera_model",
                    "camera_key",
                    "firmware",
                    "geometry",
                    "validation_geometry",
                )
            ],
            sort_keys=True,
        )
        modes = groups.setdefault(key, {})
        if r["mode"] in modes:
            raise ValueError("Duplicate mode in comparison")
        modes[r["mode"]] = r
    result = []
    for modes in groups.values():
        if set(modes) != {"PP", "CREATIVE_LOOK"}:
            raise ValueError("Need matched PP and Creative Look measurements")
        pp = modes["PP"]
        cl = modes["CREATIVE_LOOK"]
        for stage in ("best", "validation"):
            if pp[stage]["actual_exposure"] != cl[stage]["actual_exposure"]:
                raise ValueError(
                    "Exposure differs between PP and Creative Look observations"
                )
        result.append(
            dict(
                source_lut=pp["source_lut"],
                origin=pp["origin"],
                calibration_mode=pp["calibration_mode"],
                confidence=pp["confidence"],
                best_fit={k: r["best"]["metrics"] for k, r in modes.items()},
                independent_scene={
                    k: r["validation"]["metrics"] for k, r in modes.items()
                },
            )
        )
    return result
