"""Convert a Blockbench Java Block .bbmodel into GeckoLib bedrock geo.json.

Dima ships Java Block. GeckoLib needs minecraft:geometry. This is the bridge:
center on the 16-cube, flip X, keep the outliner as bones, skip the helper hitbox.
"""

from __future__ import annotations

import argparse
import base64
import io
import json
import re
import sys
from pathlib import Path

NAME_MAP = {
	"Чешуйник": "root",
	"Head": "head",
	"Main Head": "main_head",
	"Body": "body",
	"Neck": "neck",
	"Hand Left": "arm_left",
	"Hand Right": "arm_right",
	"Arm Left": "forearm_left",
	"Arm Right": "forearm_right",
	"Shoulder Left": "shoulder_left",
	"Shoulder Right": "shoulder_right",
	"Leg Left": "leg_left",
	"Leg Right": "leg_right",
	"Tail": "tail_base",
	"Wide Tail": "tail_mid",
	"Tail Tip": "tail_tip",
	"Eye_Left": "eye_left",
	"Eye_Right": "eye_right",
}

DEFAULT_ORIGINS = {
	(8, 8, 8),
	(7, 6, 8),
	(0, 0, 0),
	(0, 0, 8),
	(8, 0, 7),
}


def r(value: float) -> float:
	return round(float(value), 5)


def sanitize(name: str) -> str:
	mapped = NAME_MAP.get(name)
	if mapped:
		return mapped
	slug = re.sub(r"[^a-z0-9]+", "_", name.lower()).strip("_")
	return slug or "bone"


def unique(name: str, used: set[str]) -> str:
	candidate = name
	index = 2
	while candidate in used:
		candidate = f"{name}_{index}"
		index += 1
	used.add(candidate)
	return candidate


def java_to_bedrock_point(x: float, y: float, z: float) -> list[float]:
	return [r(8.0 - x), r(y), r(z - 8.0)]


def cube_geo(element: dict, uv_scale: float) -> dict | None:
	from_xyz = element["from"]
	to_xyz = element["to"]
	size = [to_xyz[0] - from_xyz[0], to_xyz[1] - from_xyz[1], to_xyz[2] - from_xyz[2]]
	if all(abs(part) < 1e-6 for part in size):
		return None
	origin = java_to_bedrock_point(to_xyz[0], from_xyz[1], from_xyz[2])
	cube = {
		"origin": origin,
		"size": [r(abs(size[0]) or 0.01), r(abs(size[1]) or 0.01), r(abs(size[2]) or 0.01)],
	}

	rotation, pivot = cube_rotation(element)
	if rotation != [0, 0, 0]:
		cube["rotation"] = rotation
		cube["pivot"] = pivot

	faces = element.get("faces") or {}
	if faces:
		uv = {}
		# X-flip swaps east/west.
		face_map = {
			"north": "north",
			"south": "south",
			"up": "up",
			"down": "down",
			"east": "west",
			"west": "east",
		}
		for src, dest in face_map.items():
			face = faces.get(src)
			if not face or "uv" not in face:
				continue
			u1, v1, u2, v2 = face["uv"]
			uv[dest] = {
				"uv": [r(u1 * uv_scale), r(v1 * uv_scale)],
				"uv_size": [r((u2 - u1) * uv_scale), r((v2 - v1) * uv_scale)],
			}
		if uv:
			cube["uv"] = uv
	return cube


def cube_rotation(element: dict) -> tuple[list[float], list[float]]:
	origin = element.get("origin") or [8, 8, 8]
	pivot = java_to_bedrock_point(origin[0], origin[1], origin[2])
	raw = element.get("rotation")
	if raw is None:
		return [0, 0, 0], pivot
	if isinstance(raw, dict) and "axis" in raw:
		angles = [0.0, 0.0, 0.0]
		axis = {"x": 0, "y": 1, "z": 2}[raw["axis"]]
		angles[axis] = float(raw.get("angle") or 0)
		if "origin" in raw:
			origin = raw["origin"]
			pivot = java_to_bedrock_point(origin[0], origin[1], origin[2])
	elif isinstance(raw, dict):
		angles = [float(raw.get("x") or 0), float(raw.get("y") or 0), float(raw.get("z") or 0)]
	else:
		angles = [float(raw[0]), float(raw[1]), float(raw[2])]
	# Mirror X: yaw and roll invert.
	return [r(angles[0]), r(-angles[1]), r(-angles[2])], pivot


def group_pivot(group: dict, elements_by_id: dict, cube_ids: list[str]) -> list[float]:
	origin = tuple(round(float(v), 5) for v in (group.get("origin") or [8, 8, 8]))
	if origin not in DEFAULT_ORIGINS:
		return java_to_bedrock_point(*group["origin"])
	origins = []
	for cube_id in cube_ids:
		element = elements_by_id.get(cube_id)
		if not element:
			continue
		raw = element.get("origin") or element["from"]
		origins.append(raw)
	if origins:
		cx = sum(o[0] for o in origins) / len(origins)
		cy = sum(o[1] for o in origins) / len(origins)
		cz = sum(o[2] for o in origins) / len(origins)
		return java_to_bedrock_point(cx, cy, cz)
	return java_to_bedrock_point(*origin)


def walk(
	node: dict | str,
	parent: str | None,
	groups_by_id: dict,
	elements_by_id: dict,
	used: set[str],
	bones: list[dict],
	uv_scale: float,
) -> None:
	if isinstance(node, str):
		return
	group = groups_by_id.get(node.get("uuid", ""))
	if group is None:
		return
	name = group.get("name") or "bone"
	if name.lower() == "hitbox":
		return

	children = node.get("children") or []
	cube_ids = [child for child in children if isinstance(child, str)]
	child_nodes = [child for child in children if isinstance(child, dict)]
	bone_name = unique(sanitize(name), used)
	cubes = []
	eye_bones = []
	for cube_id in cube_ids:
		element = elements_by_id.get(cube_id)
		if not element or (element.get("name") or "").lower() == "hitbox":
			continue
		element_name = element.get("name") or ""
		if element_name in ("Eye_Left", "Eye_Right"):
			eye_name = unique(sanitize(element_name), used)
			eye_cube = cube_geo(element, uv_scale)
			eye_bones.append({
				"name": eye_name,
				"parent": bone_name,
				"pivot": cube_rotation(element)[1],
				"cubes": [eye_cube] if eye_cube else [],
			})
			continue
		geo = cube_geo(element, uv_scale)
		if geo:
			cubes.append(geo)

	bone = {
		"name": bone_name,
		"pivot": group_pivot(group, elements_by_id, cube_ids),
	}
	if parent:
		bone["parent"] = parent
	if cubes:
		bone["cubes"] = cubes
	bones.append(bone)
	bones.extend(eye_bones)

	for child in child_nodes:
		walk(child, bone_name, groups_by_id, elements_by_id, used, bones, uv_scale)


def fix_default_pivots(bones: list[dict]) -> None:
	children: dict[str, list[dict]] = {}
	for bone in bones:
		parent = bone.get("parent")
		if parent:
			children.setdefault(parent, []).append(bone)
	for bone in bones:
		if bone["name"] == "root":
			bone["pivot"] = [0, 0, 0]
			continue
		pivot = bone.get("pivot") or [0, 0, 0]
		if pivot != [0.0, 8.0, 0.0] and pivot != [0, 8, 0]:
			continue
		kids = children.get(bone["name"]) or []
		if kids:
			bone["pivot"] = list(kids[0].get("pivot") or [0, 0, 0])


def extract_png(texture: dict) -> bytes | None:
	source = texture.get("source") or ""
	if source.startswith("data:image"):
		return base64.b64decode(source.split(",", 1)[1])
	return None


def make_skin(png_bytes: bytes, out_size: int) -> bytes:
	from PIL import Image

	src = Image.open(io.BytesIO(png_bytes)).convert("RGBA")
	dst = src.resize((out_size, out_size), Image.Resampling.NEAREST)
	pixels = dst.load()
	opaque = []
	for y in range(dst.height):
		for x in range(dst.width):
			r, g, b, a = pixels[x, y]
			if a > 16 and (r + g + b) > 12:
				opaque.append((r, g, b, 255))
	fill = opaque[len(opaque) // 2] if opaque else (90, 90, 90, 255)
	for y in range(dst.height):
		for x in range(dst.width):
			r, g, b, a = pixels[x, y]
			if a <= 16 or (r + g + b) <= 12:
				pixels[x, y] = fill
			else:
				pixels[x, y] = (r, g, b, 255)
	buf = io.BytesIO()
	dst.save(buf, format="PNG")
	return buf.getvalue()


def convert(bbmodel_path: Path, geo_path: Path, png_path: Path, identifier: str) -> None:
	data = json.loads(bbmodel_path.read_text(encoding="utf-8"))
	fmt = (data.get("meta") or {}).get("model_format")
	if fmt not in (None, "java_block"):
		print(f"warning: expected java_block, got {fmt}", file=sys.stderr)

	resolution = data.get("resolution") or {}
	src_w = int(resolution.get("width") or 16)
	uv_scale = 128 / src_w if src_w else 4
	elements_by_id = {element["uuid"]: element for element in data.get("elements") or []}
	groups_by_id = {group["uuid"]: group for group in data.get("groups") or []}

	bones: list[dict] = []
	used: set[str] = set()
	for node in data.get("outliner") or []:
		walk(node, None, groups_by_id, elements_by_id, used, bones, uv_scale)

	if not any(bone["name"] == "root" for bone in bones):
		bones.insert(0, {"name": "root", "pivot": [0, 0, 0]})
		if len(bones) > 1:
			bones[1]["parent"] = "root"

	fix_default_pivots(bones)

	geo = {
		"format_version": "1.12.0",
		"minecraft:geometry": [
			{
				"description": {
					"identifier": identifier,
					"texture_width": 128,
					"texture_height": 128,
					"visible_bounds_width": 4,
					"visible_bounds_height": 3,
					"visible_bounds_offset": [0, 1.5, 0],
				},
				"bones": bones,
			}
		],
	}
	geo_path.parent.mkdir(parents=True, exist_ok=True)
	geo_path.write_text(json.dumps(geo, indent="\t", ensure_ascii=False) + "\n", encoding="utf-8")

	textures = data.get("textures") or []
	body = next((tex for tex in textures if "main" in (tex.get("name") or "").lower()), None)
	if body is None and textures:
		body = max(textures, key=lambda tex: int(tex.get("width") or 0))
	if body and extract_png(body):
		png_path.parent.mkdir(parents=True, exist_ok=True)
		png_path.write_bytes(make_skin(extract_png(body), 128))

	print(f"bones {len(bones)} cubes {sum(len(b.get('cubes') or []) for b in bones)}")
	print(f"wrote {geo_path}")
	print(f"wrote {png_path}")


def main() -> None:
	parser = argparse.ArgumentParser()
	parser.add_argument("bbmodel", type=Path)
	parser.add_argument("--geo", type=Path, required=True)
	parser.add_argument("--png", type=Path, required=True)
	parser.add_argument("--id", default="geometry.silverfishyr")
	args = parser.parse_args()
	convert(args.bbmodel, args.geo, args.png, args.id)


if __name__ == "__main__":
	main()
