#!/usr/bin/env python3
"""Placeholder animation clips for the Silverfishyr.

The code asks for `shooting` and `hands_up`, Dima has not drawn them yet, and GeckoLib
warns (and plays nothing) for a clip name that is not in the file. This script derives
both from the clips he *has* delivered, so the Java side is complete today:

* `shooting` — a copy of `attack`, the 0.75 s lunge. Same bones, own name.
* `hands_up` — a morph from the first `hide` pose to the first `idle` pose: the mob
  uncurls from the camouflage crouch into its standing pose over 0.75 s.

Both are meant to be **replaced by the artist**, not edited. Re-running this script with
`--force` overwrites them, so keep Dima's export out of the way; without `--force` an
existing clip with the same name is left alone.

    python tools/make-placeholder-animations.py [--force] [--check]
"""

from __future__ import annotations

import argparse
import copy
import sys
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
ANIM = (
    PROJECT
    / "src"
    / "client"
    / "resources"
    / "assets"
    / "silverfishyr"
    / "geckolib"
    / "animations"
    / "entity"
    / "silverfishyr.animation.json"
)

STAND_LENGTH = 0.75


def pose_vector(value):
    """A channel value in this file is either `{"vector": [..]}` (static pose) or a
    time-keyed map of those. Both reduce to one `[x, y, z]` triple."""
    if isinstance(value, list):
        return value
    if isinstance(value, dict):
        if "vector" in value:
            return value["vector"]
        # A time-keyed map: the first pose is the smallest time, not the first key.
        first = min(value.items(), key=lambda kv: float(kv[0]))
        return pose_vector(first[1])
    raise ValueError(f"unexpected channel value: {value!r}")


def first_pose(bones: dict) -> dict:
    """Per-bone channel vectors, ready to be re-keyed as a single starting pose."""
    pose = {}
    for bone, channels in bones.items():
        if not isinstance(channels, dict):
            continue
        entry = {}
        for channel, value in channels.items():
            try:
                entry[channel] = pose_vector(value)
            except ValueError:
                continue
        if entry:
            pose[bone] = entry
    return pose


def build_hands_up(animations: dict) -> dict:
    hide = first_pose(animations["hide"]["bones"])
    idle = first_pose(animations["idle"]["bones"])
    bones = {}
    for bone in sorted(set(hide) | set(idle)):
        channels = {}
        for channel in sorted(set(hide.get(bone, {})) | set(idle.get(bone, {}))):
            start = hide.get(bone, {}).get(channel)
            end = idle.get(bone, {}).get(channel)
            if start is None and end is None:
                continue
            # A bone the artist only animates in one of the two clips holds that value:
            # that is what the engine does with an unanimated bone anyway.
            start = start if start is not None else end
            end = end if end is not None else start
            if start == end:
                channels[channel] = {"vector": start}
            else:
                channels[channel] = {
                    f"{0.0:.1f}": {"vector": start},
                    f"{STAND_LENGTH:.2f}": {"vector": end},
                }
        if channels:
            bones[bone] = channels
    return {"animation_length": STAND_LENGTH, "bones": bones}


def build_shooting(animations: dict) -> dict:
    attack = copy.deepcopy(animations["attack"])
    attack.pop("loop", None)  # a one-shot clip; a stale loop flag would hold the pose
    return attack


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--force", action="store_true", help="overwrite clips that already exist")
    ap.add_argument("--check", action="store_true", help="report what would change, write nothing")
    args = ap.parse_args()

    import json

    data = json.loads(ANIM.read_text(encoding="utf-8"))
    animations = data["animations"]

    wanted = {
        "shooting": build_shooting(animations),
        "hands_up": build_hands_up(animations),
    }

    changed = []
    for name, clip in wanted.items():
        if name in animations and not args.force:
            print(f"keep    {name} (already in the file; use --force to regenerate)")
            continue
        animations[name] = clip
        changed.append(name)

    if not changed:
        print("nothing to do")
        return 0

    data["animations"] = animations
    if args.check:
        print("would write: " + ", ".join(changed))
        return 0

    ANIM.write_text(json.dumps(data, ensure_ascii=False, indent="\t") + "\n", encoding="utf-8")
    for name in changed:
        clip = wanted[name]
        bones = len(clip.get("bones", {}))
        length = clip.get("animation_length", 0)
        print(f"write   {name}: {bones} bones, {length}s")
    print(f"ok      {ANIM.relative_to(PROJECT)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
