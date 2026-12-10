import importlib.util
from pathlib import Path

import pytest
import rawpy


script = Path(__file__).resolve().parents[2] / "scripts" / "verify_ftp_inbox.py"
spec = importlib.util.spec_from_file_location("verify_ftp_inbox", script)
probe = importlib.util.module_from_spec(spec)
spec.loader.exec_module(probe)


def test_inventory(tmp_path):
    inbox = tmp_path / "inbox"
    inbox.mkdir()
    original = tmp_path / "picture.ARW"
    original.write_bytes(b"original")
    with pytest.raises(ValueError, match="at least one"):
        probe.verify(inbox, [])
    for names in ([], ["unexpected.ARW"], ["picture.ARW", "unexpected.ARW"]):
        for child in inbox.iterdir():
            child.unlink()
        for name in names:
            (inbox / name).touch()
        with pytest.raises(ValueError, match="inventory"):
            probe.verify(inbox, [original])


def test_same_file_and_duplicate_sources(tmp_path):
    raw = tmp_path / "image.ARW"
    raw.touch()
    with pytest.raises(ValueError, match="independent"):
        probe.verify(tmp_path, [raw])
    with pytest.raises(ValueError, match="inventory"):
        probe.verify(tmp_path, [raw, raw])


def test_partial_and_undecodable(tmp_path):
    inbox = tmp_path / "inbox"
    inbox.mkdir()
    raw = tmp_path / "frame.ARW"
    raw.write_bytes(b"invalid camera file")
    target = inbox / raw.name
    target.write_bytes(b"invalid")
    with pytest.raises(ValueError, match="Incomplete"):
        probe.verify(inbox, [raw])
    target.write_bytes(raw.read_bytes())
    with pytest.raises(rawpy.LibRawError):
        probe.verify(inbox, [raw])
    assert raw.read_bytes() == target.read_bytes() == b"invalid camera file"
