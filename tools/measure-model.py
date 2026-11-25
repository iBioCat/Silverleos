#!/usr/bin/env python3
"""How tall the Silverfishyr actually is, and whether the hitbox agrees.

The hitbox in `ModEntities` and the model Dima exports are connected by hand and by nothing
else — the notes warn about it, and the warning is the whole mechanism:

> Если Дима заметно поменяет рост модели, надо править `sized()` в `ModEntities`.

This script turns that warning into a number. It walks the geo hierarchy (bones have pivots
and rest rotations, cubes are positioned in model space under them), finds the highest and
lowest point of the rest pose in blocks, and compares the result with the `sized()` of the
first mob in `ModEntities`. Vertex Y is what a player can hit, so that is what the hitbox
should match.

Two things this deliberately does not do: it does not apply animation poses (they shift
bones by a unit or two — `hide`, the deepest one, lowers the body by 2 units, i.e. 0.125 of
a block), and it does not resolve Euler order the way the renderer does. It is a sanity
check on proportions, not a skinning engine; the error is far below the tolerance.

Width is printed but never compared: the arms are outstretched, so the mesh is wider than
any sane hitbox. Height is the number that matters, because it is what an arrow misses.

    python tools/measure-model.py
    python tools/measure-model.py --check    # exit 1 if the hitbox has drifted
"""

from __future__ import annotations

import argparse
import json
import math
import re
import sys
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
GEO = (
    PROJECT
    / "src"
    / "client"
    / "resources"
    / "assets"
    / "silverfishyr"
    / "geckolib"
    / "models"
    / "entity"
    / "silverfishyr.geo.json"
)
ENTITIES = (
    PROJECT
    / "src"
    / "main"
    / "java"
    / "com"
    / "ibiocat"
    / "silverfishyr"
    / "registry"
    / "ModEntities.java"
)

# One block is 16 model units.
UNITS_PER_BLOCK = 16.0
# A hitbox may reasonably be a little taller than the mesh: the model has no collision
# margins of its own, and arrows fly through gaps the eye reads as part of the body.
TOLERANCE = 0.25


def matmul(a, b):
    """4x4 matrices as row-major tuples; only the parts we need."""
    return tuple(
        tuple(sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)) for i in range(4)
    )


def translate(x, y, z):
    return ((1.0, 0.0, 0.0, x), (0.0, 1.0, 0.0, y), (0.0, 0.0, 1.0, z), (0.0, 0.0, 0.0, 1.0))


def rotation(x, y, z):
    """ZYX order, which is what the exporter writes and good enough for a height check."""
    rx, ry, rz = (math.radians(v) for v in (x, y, z))
    cx, sx = math.cos(rx), math.sin(rx)
    cy, sy = math.cos(ry), math.sin(ry)
    cz, sz = math.cos(rz), math.sin(rz)
    mx = ((1, 0, 0, 0), (0, cx, -sx, 0), (0, sx, cx, 0), (0, 0, 0, 1))
    my = ((cy, 0, sy, 0), (0, 1, 0, 0), (-sy, 0, cy, 0), (0, 0, 0, 1))
    mz = ((cz, -sz, 0, 0), (sz, cz, 0, 0), (0, 0, 1, 0), (0, 0, 0, 1))
    return matmul(matmul(mz, my), mx)


def apply(matrix, point):
    x, y, z = point
    return (
        matrix[0][0] * x + matrix[0][1] * y + matrix[0][2] * z + matrix[0][3],
        matrix[1][0] * x + matrix[1][1] * y + matrix[1][2] * z + matrix[1][3],
        matrix[2][0] * x + matrix[2][1] * y + matrix[2][2] * z + matrix[2][3],
    )


def bone_world(bone, resolved, by_name):
    """Pivot-relative rest transform, chained through the parents.

    A parent can be declared after its child, so resolution is recursive and memoised
    rather than one pass in file order.
    """
    name = bone["name"]
    if name in resolved:
        return resolved[name]

    parent = bone.get("parent")
    base = bone_world(by_name[parent], resolved, by_name) if parent in by_name else None
    pivot = bone.get("pivot") or [0.0, 0.0, 0.0]
    rest = bone.get("rotation") or [0.0, 0.0, 0.0]
    local = matmul(
        matmul(translate(*pivot), rotation(*rest)),
        translate(-pivot[0], -pivot[1], -pivot[2]),
    )
    matrix = matmul(base, local) if base else local
    resolved[name] = matrix
    return matrix


def measure():
    geo = json.loads(GEO.read_text(encoding="utf-8"))
    bones = geo["minecraft:geometry"][0]["bones"]
    by_name = {bone["name"]: bone for bone in bones}
    resolved = {}

    low = [float("inf")] * 3
    high = [float("-inf")] * 3
    cubes = 0
    for bone in bones:
        world = bone_world(bone, resolved, by_name)
        for cube in bone.get("cubes", []):
            cubes += 1
            origin = cube["origin"]
            size = cube["size"]
            for dx in (0, size[0]):
                for dy in (0, size[1]):
                    for dz in (0, size[2]):
                        point = apply(world, (origin[0] + dx, origin[1] + dy, origin[2] + dz))
                        for axis in range(3):
                            low[axis] = min(low[axis], point[axis])
                            high[axis] = max(high[axis], point[axis])

    return {
        "cubes": cubes,
        "bones": len(bones),
        "feet": low[1] / UNITS_PER_BLOCK,
        "top": high[1] / UNITS_PER_BLOCK,
        "height": (high[1] - low[1]) / UNITS_PER_BLOCK,
        "width": (high[0] - low[0]) / UNITS_PER_BLOCK,
        "depth": (high[2] - low[2]) / UNITS_PER_BLOCK,
    }


def hitbox():
    """The `sized()` of the first mob in ModEntities — the Silverfishyr's by convention."""
    source = ENTITIES.read_text(encoding="utf-8")
    sized = re.search(r"\.sized\(([\d.]+)f,\s*([\d.]+)f\)", source)
    eye = re.search(r"\.eyeHeight\(([\d.]+)f\)", source)
    if not sized:
        return None
    return {
        "width": float(sized.group(1)),
        "height": float(sized.group(2)),
        "eye": float(eye.group(1)) if eye else None,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="fail when the hitbox drifted")
    parser.add_argument("--tolerance", type=float, default=TOLERANCE,
                        help=f"allowed |hitbox - model| in blocks (default {TOLERANCE})")
    args = parser.parse_args()

    if not GEO.exists():
        print(f"no model at {GEO}", file=sys.stderr)
        return 1

    model = measure()
    box = hitbox()

    print(f"model: {model['bones']} bones, {model['cubes']} cubes")
    print(f"  height {model['height']:.3f} blocks (feet at {model['feet']:+.3f}, "
          f"top at {model['top']:.3f})")
    print(f"  width  {model['width']:.3f}, depth {model['depth']:.3f}")

    if box is None:
        print("could not read sized() from ModEntities", file=sys.stderr)
        return 1

    print(f"hitbox: {box['width']:.2f} x {box['height']:.2f}"
          + (f", eye {box['eye']:.2f}" if box["eye"] else ""))
    difference = box["height"] - model["height"]
    print(f"  difference {difference:+.3f} blocks")

    problems = []
    if abs(difference) > args.tolerance:
        problems.append(
            f"hitbox is {difference:+.3f} off the model "
            f"(tolerance {args.tolerance:.2f}); fix sized() in ModEntities"
        )
    if abs(model["feet"]) > 0.05:
        problems.append(f"feet are at {model['feet']:+.3f}, not on the zero line")

    for problem in problems:
        print(f"  ! {problem}", file=sys.stderr)

    if args.check and problems:
        return 1
    if not problems:
        print("  ok")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
