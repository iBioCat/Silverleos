#!/usr/bin/env python3
"""The leg region of the Silverfishyr skin, as a mask the camouflage reads.

Canon says camouflage should put *the floor on the legs and the walls on the body*.
Today `CamoPainter` blends every block face into one average and tiles it over the whole
skin, so the boot picks up as much grass as the chest does. The fix needs to know which
texels belong to a leg — and that answer lives in the animated model, not in the texture:
the mob is built from 64 bones with per-face UV rectangles, hand-packed, so legs and body
are interleaved across the atlas rather than split down the middle.

This script rasterises those rectangles into a 64x64 mask: white where the texel is used
by a leg bone, black everywhere else. The client reads it as a texture, which keeps the
Java side free of geo parsing and lets the mask be eyeballed (and corrected by hand) as
an ordinary image.

Leg bones are recognised by name — `Foot`, `Shin`, `Hip` on both sides, plus their `_Skin`
counterparts. If Dima renames bones, the summary printed below is where to notice it.

    python tools/make-camo-regions.py           # write the mask
    python tools/make-camo-regions.py --check   # exit 1 if the mask on disk is stale
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from PIL import Image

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
MASK = (
    PROJECT
    / "src"
    / "client"
    / "resources"
    / "assets"
    / "silverfishyr"
    / "textures"
    / "entity"
    / "silverfishyr_camo_regions.png"
)

LEG_WORDS = ("foot", "shin", "hip")
FACES = ("north", "east", "south", "west", "up", "down")


def is_leg(bone_name: str) -> bool:
    lowered = bone_name.lower()
    return any(word in lowered for word in LEG_WORDS)


def box_uv(uv, size):
    """Bedrock box unwrap, for the cubes that name one `[u, v]` instead of six faces.

    None of the mob's cubes use this today — they all carry per-face rectangles — but a
    hand-edited or re-exported model can switch, and the difference is a silently wrong
    mask rather than a crash, so it is worth spelling out.
    """
    u, v = uv
    width, height, depth = size
    return {
        "up": (u + depth, v, width, depth),
        "down": (u + depth + width, v, width, depth),
        "east": (u, v + depth, depth, height),
        "north": (u + depth, v + depth, width, height),
        "west": (u + depth + width, v + depth, depth, height),
        "south": (u + 2 * depth + width, v + depth, width, height),
    }


def face_rectangles(cube):
    """Every texture rectangle one cube occupies, as `(x, y, w, h)` with positive sizes."""
    uv = cube.get("uv")
    if uv is None:
        return []
    if isinstance(uv, list):
        rectangles = box_uv(uv, cube["size"])
    else:
        rectangles = {}
        for face in FACES:
            entry = uv.get(face)
            if not entry:
                continue
            u, v = entry["uv"]
            w, h = entry.get("uv_size", (0, 0))
            rectangles[face] = (u, v, w, h)

    out = []
    for u, v, w, h in rectangles.values():
        # A negative size is how the format says "this face is mirrored". For a mask the
        # direction does not matter — the texels are the same either way.
        x, y, w, h = int(u), int(v), abs(int(w)), abs(int(h))
        if w and h:
            out.append((x, y, w, h))
    return out


def build_mask():
    geo = json.loads(GEO.read_text(encoding="utf-8"))
    description = geo["minecraft:geometry"][0]["description"]
    width = int(description.get("texture_width", 64))
    height = int(description.get("texture_height", 64))
    bones = geo["minecraft:geometry"][0]["bones"]

    # 0 = not a leg, 1 = leg. Legs win an overlap: the whole point of the mask is that
    # these texels show the floor, and a bone that merely shares them is not the owner.
    mask = [[0] * width for _ in range(height)]
    leg_bones, other_faces, leg_faces = [], 0, 0
    out_of_bounds = 0

    for bone in bones:
        if is_leg(bone["name"]):
            leg_bones.append(bone["name"])
        for cube in bone.get("cubes", []):
            for x, y, w, h in face_rectangles(cube):
                if is_leg(bone["name"]):
                    leg_faces += 1
                else:
                    other_faces += 1
                for py in range(y, y + h):
                    for px in range(x, x + w):
                        if not (0 <= px < width and 0 <= py < height):
                            out_of_bounds += 1
                            continue
                        if is_leg(bone["name"]):
                            mask[py][px] = 1

    covered = sum(sum(row) for row in mask)
    return mask, width, height, {
        "bones": leg_bones,
        "leg_faces": leg_faces,
        "other_faces": other_faces,
        "covered": covered,
        "total": width * height,
        "out_of_bounds": out_of_bounds,
    }


def to_image(mask, width, height):
    image = Image.new("RGB", (width, height), (0, 0, 0))
    pixels = image.load()
    for y in range(height):
        for x in range(width):
            if mask[y][x]:
                pixels[x, y] = (255, 255, 255)
    return image


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="only verify the file on disk")
    args = parser.parse_args()

    if not GEO.exists():
        print(f"no model at {GEO}", file=sys.stderr)
        return 1

    mask, width, height, stats = build_mask()
    image = to_image(mask, width, height)

    if args.check:
        if not MASK.exists():
            print("mask is missing — run this script without --check", file=sys.stderr)
            return 1
        existing = Image.open(MASK).convert("RGB")
        if existing.tobytes() != image.tobytes():
            print("mask is stale — re-run this script", file=sys.stderr)
            return 1
        print(f"up to date: {MASK.relative_to(PROJECT)}")
        return 0

    MASK.parent.mkdir(parents=True, exist_ok=True)
    image.save(MASK)
    print(f"wrote {MASK.relative_to(PROJECT)} ({width}x{height})")
    print(f"  leg bones ({len(stats['bones'])}): {', '.join(stats['bones'])}")
    print(f"  faces: {stats['leg_faces']} leg, {stats['other_faces']} other")
    share = 100.0 * stats["covered"] / stats["total"]
    print(f"  floor takes {stats['covered']} of {stats['total']} texels ({share:.1f}%)")
    if stats["out_of_bounds"]:
        print(f"  WARNING: {stats['out_of_bounds']} texels outside the texture", file=sys.stderr)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
