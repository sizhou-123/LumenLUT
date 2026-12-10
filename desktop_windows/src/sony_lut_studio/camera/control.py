"""Guard USB property transactions using live state and durable local snapshots."""

from abc import ABC, abstractmethod
from datetime import datetime, timezone
import json
import os
from pathlib import Path
from threading import RLock
from time import monotonic, sleep
from uuid import uuid4

from ..contracts import read_json

CATALOG = read_json(Path(__file__).with_name("catalog.json"))
# Changing a preset, gamma, or base look can reset multiple dependent properties.
# Restrict autonomous changes to independent controls within the current bank.
CONTROL_KEYS = {key for key in CATALOG if key.startswith(("pp.", "look."))} - {
    "pp.Gamma",
    "pp.ColorMode",
    "pp.KneeMode",
    "pp.DetailAdjustMode",
    "look.CustomLook",
}


CONTROL_KEYS.update(("wb_ab", "wb_gm"))


def now():
    return datetime.now(timezone.utc).isoformat()


def persist(path, data):
    temp = path.with_name(path.name + "." + uuid4().hex + ".tmp")
    try:
        with temp.open("x", encoding="utf-8") as file:
            json.dump(data, file, indent=2, ensure_ascii=False, allow_nan=False)
            file.flush()
            os.fsync(file.fileno())
        os.replace(temp, path)
    finally:
        temp.unlink(missing_ok=True)


class SafetyError(RuntimeError):
    pass


def manual(key, value):
    if key.startswith("pp."):
        menu = "曝光/颜色 > 色彩/色调 > 图片配置文件 > 当前 PP"
    elif key.startswith("look."):
        menu = "曝光/颜色 > 色彩/色调 > 创意外观 > 当前外观"
    else:
        menu = "曝光/颜色 > " + {
            "white_balance": "白平衡",
            "iso": "ISO",
            "exposure_ev": "曝光补偿",
            "exposure_mode": "曝光模式",
            "pp_slot": "图片配置文件",
            "look_base": "创意外观",
        }.get(key, key)
    return {"status": "MANUAL_REQUIRED", "menu": menu, "property": key, "target": value}


class AbstractCamera(ABC):
    """Low-level implementations only provide live observations and transport primitives."""

    settle_seconds = 2.0

    def __init__(self, shared, directory):
        from ..contracts import Contracts

        self.contracts = Contracts(shared)
        self.directory = Path(directory)
        self.lock = RLock()
        self.verified = set()
        self.mismatched = set()
        self.pending = None
        self.capture_backup = None

    @abstractmethod
    def observe(self):
        """Return origin, camera_id, firmware, static capture state and properties."""

    @abstractmethod
    def _set(self, key, value):
        pass

    @abstractmethod
    def _capture(self, destination):
        pass

    @staticmethod
    def context(state):
        p = state["properties"]
        return (
            state["origin"],
            state["camera_id"],
            state["firmware"],
            state["mode"],
            *(
                p.get(k, {}).get("value")
                for k in (
                    "pp_slot",
                    "look_base",
                    "look.CustomLook",
                    "pp.Gamma",
                    "iso",
                    "exposure_mode",
                )
            ),
        )

    @staticmethod
    def guard(state):
        if state["camera_model"] != "ILCE-7CM2" or not state["camera_id"]:
            raise SafetyError("Camera identity unavailable")
        if state["static_ok"] is not True or state["mode"] not in (
            "PP",
            "CREATIVE_LOOK",
        ):
            raise SafetyError(
                "Require confirmed still RAW+JPEG, sRGB, HLG off and active profile"
            )

    def _allowed(self, state, key, value):
        p = state["properties"].get(key, {})
        if key not in CONTROL_KEYS or not p.get("read") or not p.get("write"):
            return False
        if (key.startswith("pp.") and state["mode"] != "PP") or (
            key.startswith("look.") and state["mode"] != "CREATIVE_LOOK"
        ):
            return False
        if key == "look.Saturation" and state.get("monochrome", True):
            return False
        return (
            type(value) is int
            and value in p.get("allowed", [])
            and p["value"] in p["allowed"]
        )

    def _checked_set(self, state, key, value):
        before = self.observe()
        self.guard(before)
        if self.context(before) != self.context(state) or not self._allowed(
            before, key, value
        ):
            raise SafetyError("Device, bank or allowed values changed")
        self._set(key, value)
        deadline = monotonic() + self.settle_seconds
        while True:
            after = self.observe()
            self.guard(after)
            if self.context(after) != self.context(state):
                raise SafetyError("Device or active bank changed during write")
            item = after["properties"].get(key, {})
            if item.get("read") and item.get("value") == value:
                return
            if monotonic() >= deadline:
                self.verified.discard((self.context(state), key))
                self.mismatched.add((self.context(state), key))
                raise SafetyError(f"Readback mismatch: {key}")
            sleep(0.05)

    def _check_pending(self, state):
        if not self.pending:
            for path in self.directory.glob("camera_backup_*.json"):
                record = read_json(path)
                if (
                    (record["phase"] == "PENDING" or (record["phase"] == "AWAITING_CAPTURE_RESTORE" and path != self.capture_backup))
                    and record["state"]["camera_id"] == state["camera_id"]
                    and record["state"]["origin"] == state["origin"]
                ):
                    self.pending = path
                    break
        if self.pending:
            raise SafetyError(f"Restore interrupted transaction: {self.pending}")

    def _snapshot(self, state, changes):
        required = ["white_balance", "exposure_mode", "iso", "pp_slot"]
        required += ["pp.Gamma"] if state["mode"] == "PP" else ["look_base"]
        if any(not state["properties"].get(key, {}).get("read") for key in required):
            raise SafetyError(
                "Cannot back up active bank, white balance, exposure mode and ISO"
            )
        self.directory.mkdir(parents=True, exist_ok=True)
        stamp = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S%fZ")
        path = self.directory / f"camera_backup_{stamp}_{uuid4().hex[:8]}.json"
        persist(
            path,
            {
                "version": 1,
                "created_at": now(),
                "context": self.context(state),
                "state": state,
                "planned": changes,
                "attempted": [],
                "phase": "PENDING",
            },
        )
        self.pending = path
        return path

    def apply(self, changes, *, trial=False, temporary_capture=False):
        """Values are live SDK values; a trial verifies one reversible adjustment and restores it."""
        with self.lock:
            if self.capture_backup:
                raise SafetyError(f"Restore temporary capture settings: {self.capture_backup}")
            if self.pending:
                raise SafetyError(f"Restore interrupted transaction: {self.pending}")
            state = self.observe()
            self.guard(state)
            self._check_pending(state)
            if not changes or any(k not in CATALOG for k in changes):
                raise SafetyError("Unknown or empty property request")
            if any(k.startswith("pp.") for k in changes) and any(
                k.startswith("look.") for k in changes
            ):
                raise SafetyError("Mixed PP and Creative Look")
            if trial and len(changes) != 1:
                raise SafetyError("Test one property at a time")
            todo = {}
            cards = []
            ctx = self.context(state)
            for key, value in changes.items():
                p = state["properties"].get(key, {})
                if type(value) is not int:
                    raise SafetyError(f"{key}: expected a live integer property value")
                if p.get("write") and p.get("allowed") and value not in p["allowed"]:
                    raise SafetyError(f"{key}: outside live allowed values")
                if p.get("read") and value == p.get("value"):
                    continue
                if self._allowed(state, key, value) and (
                    trial or (ctx, key) in self.verified
                ):
                    todo[key] = value
                else:
                    cards.append({**manual(key, value), "current": p.get("value")})
            if not todo:
                return {"backup": None, "manual": cards}
            path = self._snapshot(state, todo)
            record = read_json(path)
            for key, value in todo.items():
                record["attempted"].append(key)
                persist(path, record)
                try:
                    self._checked_set(state, key, value)
                except Exception as exc:
                    record["error"] = str(exc)
                    persist(path, record)
                    raise SafetyError(f"{exc}. Recovery snapshot: {path}") from exc
            if trial:
                self.restore(path)
                self.verified.add((ctx, next(iter(todo))))
            else:
                record["phase"] = "AWAITING_CAPTURE_RESTORE" if temporary_capture else "APPLIED"
                if temporary_capture:
                    self.capture_backup = path
                persist(path, record)
                self.pending = None
            return {"backup": str(path), "manual": cards}

    def restore(self, path):
        with self.lock:
            path = Path(path)
            if self.pending and path.resolve() != self.pending.resolve():
                raise SafetyError("Recover the pending transaction first")
            if self.capture_backup and path.resolve() != self.capture_backup.resolve():
                raise SafetyError("Restore temporary capture settings first")
            backup = read_json(path)
            state = self.observe()
            self.guard(state)
            if list(self.context(state)) != backup["context"] or self.context(
                backup["state"]
            ) != self.context(state):
                raise SafetyError("Backup belongs to a different camera or bank")
            self.pending = path
            backup["before_restore"] = state
            backup["phase"] = "PENDING"
            persist(path, backup)
            for key in reversed(backup["attempted"]):
                old = backup["state"]["properties"][key]["value"]
                live = self.observe()
                if live["properties"].get(key, {}).get("value") != old:
                    self._checked_set(state, key, old)
            restored = self.observe()
            self.guard(restored)
            if self.context(restored) != self.context(state):
                raise SafetyError("Camera or bank changed during restoration")
            for key, item in backup["state"]["properties"].items():
                # These are observations that a shutter release legitimately changes.
                if key in {"slot1_remaining", "focus_indication", "recording_media"}:
                    continue
                if item.get("read") and "value" in item:
                    actual = restored["properties"].get(key, {})
                    if not actual.get("read") or actual.get("value") != item["value"]:
                        raise SafetyError(
                            f"Restore verification failed for {key}: {path}"
                        )
            backup["phase"] = "RESTORED"
            persist(path, backup)
            self.pending = None
            self.capture_backup = None

    def capability(self):
        with self.lock:
            state = self.observe()
            props = {}
            for key in CATALOG:
                item = state["properties"].get(key)
                if item is None:
                    props[key] = {
                        "read": "UNVERIFIED",
                        "write": "UNVERIFIED",
                        "readback": "NOT_TESTED",
                    }
                    continue
                verified = (
                    item["read"]
                    and item["write"]
                    and (self.context(state), key) in self.verified
                )
                row = {
                    "read": "SUPPORTED" if item["read"] else "UNSUPPORTED",
                    "write": "VERIFIED_WRITABLE"
                    if verified
                    else ("REPORTED_WRITABLE" if item["write"] else "READ_ONLY"),
                    "readback": "MATCHED"
                    if verified
                    else (
                        "MISMATCHED"
                        if (self.context(state), key) in self.mismatched
                        else "NOT_TESTED"
                    ),
                }
                if item.get("allowed"):
                    row["allowed_values"] = item["allowed"]
                if "code" in item:
                    row["property_code"] = hex(item["code"])
                props[key] = row
            result = {
                "schema_version": 1,
                "camera_model": state["camera_model"],
                "firmware": state["firmware"],
                "transport": "WINDOWS_CRSDK",
                "probed_at": now(),
                "origin": state["origin"],
                "properties": props,
            }
            self.contracts.validate("camera_capability", result)
            return result

    def capture(self, destination):
        with self.lock:
            if self.pending:
                raise SafetyError("Restore interrupted transaction first")
            state = self.observe()
            self.guard(state)
            self._check_pending(state)
            destination = Path(destination)
            destination.mkdir(parents=True, exist_ok=False)
            return self._capture(destination)
