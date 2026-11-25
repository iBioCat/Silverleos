"""Measure the colour of each Ionic skin, and check the Java constants against it.

The haze around an Ionic is tinted with `IonicVariant.color()`, and the potion swirls with
the effect's own colour. Both used to be picked by eye, and by eye they drifted away from
the skin Dima painted: his note of 25 Nov is "спирали вокруг него — его цвета должны быть".

So the numbers are measured, not chosen. Run this after every new export from Dima and
paste what it prints into `IonicVariant` and the three effect classes; `--check` fails when
the two disagree, which is the same style of guard `measure-model.py` uses for the hitbox.

Only texels with alpha >= 128 count: the Ionik skin is deliberately semi-transparent
(321 of 733 visible texels), and averaging the faint ones would drag the result to black.

Usage (from the repo root):
    python tools/ionic-colors.py
    python tools/ionic-colors.py --check
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
ENTITY_DIR = ROOT / "src" / "client" / "resources" / "assets" / "silverfishyr" / "textures" / "entity"
JAVA_DIR = ROOT / "src" / "main" / "java" / "com" / "ibiocat" / "silverfishyr"

# texture stem -> the file that holds the constant, and the constant's name
TARGETS = {
	"ionic": ("entity/IonicVariant.java", "SUFFOCATION"),
	"ionic_venom": ("entity/IonicVariant.java", "VENOM"),
	"ionic_sulfur": ("entity/IonicVariant.java", "CORROSION"),
}
# the same three colours, as the effect's icon tint
EFFECTS = {
	"ionic": ("effect/SuffocationEffect.java", "COLOR"),
	"ionic_venom": ("effect/VenomEffect.java", "COLOR"),
	"ionic_sulfur": ("effect/CorrosionEffect.java", "COLOR"),
}

MIN_ALPHA = 128


def average_color(path: Path) -> tuple[int, int, int, int]:
	"""Mean RGB over the texels that a player can actually see, plus how many were used."""
	image = Image.open(path).convert("RGBA")
	pixels = [p for p in image.get_flattened_data() if p[3] >= MIN_ALPHA]
	if not pixels:
		raise SystemExit(f"{path} has no texels above alpha {MIN_ALPHA}")
	count = len(pixels)
	return (
		round(sum(p[0] for p in pixels) / count),
		round(sum(p[1] for p in pixels) / count),
		round(sum(p[2] for p in pixels) / count),
		count,
	)


def constant_in(java_file: Path, name: str) -> int | None:
	"""Find `NAME("texture", 0xRRGGBB)` — the IonicVariant form."""
	text = java_file.read_text(encoding="utf-8")
	match = re.search(rf"\b{name}\(\"[^\"]+\",\s*(0x[0-9A-Fa-f]{{6}})\)", text)
	return int(match.group(1), 16) if match else None


def java_constant(java_file: Path, declaration: str) -> int | None:
	"""Find `public static final int NAME = 0xRRGGBB;` — the effect form."""
	text = java_file.read_text(encoding="utf-8")
	match = re.search(rf"{declaration}\s*=\s*(0x[0-9A-Fa-f]{{6}})", text)
	return int(match.group(1), 16) if match else None


def main() -> int:
	ap = argparse.ArgumentParser(description=__doc__)
	ap.add_argument("--check", action="store_true", help="fail when Java and textures disagree")
	args = ap.parse_args()

	failures = 0
	print("вариант        текстура          измерено  объявлено  ")
	for stem, (java_rel, variant) in TARGETS.items():
		red, green, blue, count = average_color(ENTITY_DIR / f"{stem}.png")
		measured = f"#{red:02X}{green:02X}{blue:02X}"
		declared = constant_in(JAVA_DIR / java_rel, variant)
		shown = f"#%06X" % declared if declared is not None else "не найден"
		mark = ""
		if declared is None or declared != (red << 16 | green << 8 | blue):
			mark = "  <-- расходится"
			failures += 1
		print(f"{variant:<14} {stem + '.png':<16} {measured}  {shown}{mark} ({count} texel)")

	for stem, (java_rel, declaration) in EFFECTS.items():
		red, green, blue, _ = average_color(ENTITY_DIR / f"{stem}.png")
		declared = java_constant(JAVA_DIR / java_rel, declaration)
		if declared is None or declared != (red << 16 | green << 8 | blue):
			print(f"  эффект {java_rel}: {'не найден' if declared is None else '#%06X' % declared} "
			      f"!= #{red:02X}{green:02X}{blue:02X}")
			failures += 1

	if args.check:
		if failures:
			print(f"\nрасхождений: {failures}", file=sys.stderr)
			return 1
		print("\nвсе цвета совпадают с текстурами")
	return 0


if __name__ == "__main__":
	raise SystemExit(main())
