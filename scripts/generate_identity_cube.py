"""Write the synthetic 17³ identity LUT, with red changing fastest."""

import argparse
from pathlib import Path


SIZE = 17
ROOT = Path(__file__).resolve().parents[1]


def cube_text():
    header = (
        '# Synthetic fixture. Red changes fastest.\n'
        'TITLE "Synthetic identity 17"\n'
        'LUT_3D_SIZE 17\nDOMAIN_MIN 0 0 0\nDOMAIN_MAX 1 1 1\n'
    )
    coordinates = [f"{i / (SIZE - 1):.8f}" for i in range(SIZE)]
    return header + "".join(
        f"{red} {green} {blue}\n"
        for blue in coordinates
        for green in coordinates
        for red in coordinates
    )


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path, nargs="?",
                        default=ROOT / "shared/test_vectors/identity_17.cube")
    args = parser.parse_args()
    with args.output.open("x", encoding="ascii", newline="\n") as stream:
        stream.write(cube_text())
