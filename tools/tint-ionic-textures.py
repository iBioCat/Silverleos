"""Generate the Ionic variant skins and the debuff icons.

Placeholders, not art: Dima's texture is re-hued into venom and sulfur, and the icons are
drawn from primitives. Re-run this after a new export from Dima so the three variants keep
matching his shading — or replace the generated PNGs outright once he paints them by hand.

The four effect icons are the three gases plus the Hollyphant's lift; every one of them is
still a placeholder and should be replaced by Dima's art.

Usage (from the repo root):
    python tools/tint-ionic-textures.py
"""

from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
ENTITY_DIR = ROOT / "src" / "client" / "resources" / "assets" / "silverfishyr" / "textures" / "entity"
EFFECT_DIR = ROOT / "src" / "client" / "resources" / "assets" / "silverfishyr" / "textures" / "mob_effect"

# PIL stores hue as 0..255, so these are 360-degree values divided by 360/255.
BASE_HUE = 128  # the turquoise the base texture is painted in
TARGETS = {
	"ionic_venom.png": (202, 1.0),   # purple ~285 deg
	"ionic_sulfur.png": (33, 1.0),   # yellow ~47 deg
}


def rehue(image: Image.Image, target_hue: int, value_scale: float) -> Image.Image:
	"""Rotate the hue of every saturated pixel, keep greys and alpha untouched."""
	hsv = image.convert("RGBA").convert("HSV")
	hue, sat, val = hsv.split()
	delta = target_hue - BASE_HUE
	hue = hue.point(lambda p: (p + delta) % 256)
	if value_scale != 1.0:
		val = val.point(lambda p: min(255, int(p * value_scale)))
	result = Image.merge("HSV", (hue, sat, val)).convert("RGBA")
	result.putalpha(image.convert("RGBA").getchannel("A"))
	return result


def draw_icon(shape: str, color: tuple[int, int, int]) -> Image.Image:
	size = 16
	icon = Image.new("RGBA", (size, size), (0, 0, 0, 0))
	draw = ImageDraw.Draw(icon)
	shadow = (color[0] // 3, color[1] // 3, color[2] // 3, 255)

	if shape == "bubbles":
		for cx, cy, radius in ((5, 10, 4), (11, 6, 3), (12, 12, 2)):
			draw.ellipse((cx - radius, cy - radius, cx + radius, cy + radius), fill=shadow)
		for cx, cy, radius in ((5, 10, 3), (11, 6, 2), (12, 12, 1)):
			draw.ellipse((cx - radius, cy - radius, cx + radius, cy + radius), fill=(*color, 255))
		draw.ellipse((3, 7, 5, 9), fill=(255, 255, 255, 190))

	elif shape == "droplet":
		draw.polygon([(8, 1), (4, 8), (12, 8)], fill=shadow)
		draw.ellipse((4, 6, 12, 14), fill=shadow)
		draw.polygon([(8, 2), (5, 8), (11, 8)], fill=(*color, 255))
		draw.ellipse((5, 7, 11, 13), fill=(*color, 255))
		draw.ellipse((6, 8, 8, 10), fill=(255, 255, 255, 200))

	elif shape == "corroded":
		draw.ellipse((1, 1, 14, 14), fill=shadow)
		draw.ellipse((2, 2, 13, 13), fill=(*color, 255))
		for cx, cy, radius in ((6, 6, 1), (10, 8, 1), (7, 11, 1), (10, 11, 1), (5, 9, 1)):
			draw.ellipse((cx - radius, cy - radius, cx + radius, cy + radius), fill=shadow)
		draw.ellipse((5, 4, 8, 7), fill=(255, 255, 255, 90))

	elif shape == "uplift":
		# a gold halo with a dark up-arrow: at 16 px this reads as "lifted", not "hurt"
		draw.ellipse((0, 0, 15, 15), fill=(*color, 255))
		draw.ellipse((1, 1, 14, 14), outline=shadow, width=1)
		draw.ellipse((11, 2, 13, 4), fill=(255, 255, 255, 150))
		draw.polygon([(8, 3), (3, 9), (13, 9)], fill=shadow)
		draw.rectangle((6, 8, 9, 13), fill=shadow)

	else:
		raise ValueError(f"unknown icon shape: {shape}")

	return icon


def main() -> None:
	base_path = ENTITY_DIR / "ionic.png"
	if not base_path.exists():
		raise SystemExit(f"base texture missing: {base_path}")

	base = Image.open(base_path).convert("RGBA")
	for name, (hue, value_scale) in TARGETS.items():
		out = ENTITY_DIR / name
		rehue(base, hue, value_scale).save(out)
		print(f"wrote {out.relative_to(ROOT)}")

	icons = {
		"suffocation.png": ("bubbles", (0x9F, 0xE8, 0xE8)),
		"venom.png": ("droplet", (0xC0, 0x8A, 0xF0)),
		"corrosion.png": ("corroded", (0xE8, 0xD8, 0x6A)),
		"uplift.png": ("uplift", (0xF2, 0xC1, 0x3C)),
	}
	for name, (shape, color) in icons.items():
		out = EFFECT_DIR / name
		draw_icon(shape, color).save(out)
		print(f"wrote {out.relative_to(ROOT)}")


if __name__ == "__main__":
	main()
