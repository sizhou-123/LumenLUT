"""Run the current phase's automated tests from any working directory."""

import subprocess
import sys
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]


if __name__ == "__main__":
    base_temp = ROOT / ".work" / "pytest"
    raise SystemExit(subprocess.call(
        [sys.executable, "-m", "pytest", "-q", f"--basetemp={base_temp}",
         "desktop_windows/tests", *sys.argv[1:]],
        cwd=ROOT,
    ))
