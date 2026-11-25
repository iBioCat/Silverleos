package com.ibiocat.silverfishyr.client.render;

import java.util.List;

/// Paints the camouflage skin out of block faces.
///
/// Deliberately free of Minecraft types: [CamouflageTextures] does the sprite,
/// model and tint work and hands the result here as flat pixel arrays, so the
/// colour maths can also be driven offline by `tools/camo-preview` at 8x zoom
/// instead of guessing at it in game.
final class CamoPainter {
	/// Every [Face] is baked into this square, so weights blend like with like.
	static final int FACE = 16;
	/// One loud texture must not swallow a mixed sample.
	private static final double MIN_SCALE = 0.72;
	private static final double MAX_SCALE = 1.4;

	/// A block face, already tinted and composited, plus how much it matters.
	///
	/// `pixels` is FACE x FACE ARGB; alpha 0 means "nothing here" (a leaf hole,
	/// for instance) and is skipped when averaging.
	record Face(int[] pixels, double weight) {}

	private CamoPainter() {}

	/// Returns a new `width * height` ARGB image: the original skin at `camo` 0,
	/// a collage of the given faces at `camo` 1, and a lerp in between.
	static int[] paint(int[] original, int width, int height, List<Face> faces, float camo) {
		int[] out = new int[original.length];
		if (faces.isEmpty() || camo <= 0.0F) {
			System.arraycopy(original, 0, out, 0, original.length);
			return out;
		}

		int mean = weightedMean(faces);
		double[][] scales = new double[faces.size()][];
		for (int i = 0; i < faces.size(); i++) {
			scales[i] = scaleFor(faces.get(i), mean);
		}

		int tilesX = Math.max(1, width / FACE);
		int tilesY = Math.max(1, height / FACE);
		int[] palette = palette(faces, tilesX * tilesY);

		for (int y = 0; y < height; y++) {
			int tileRow = Math.min(tilesY - 1, y / FACE);
			for (int x = 0; x < width; x++) {
				int index = y * width + x;
				int source = original[index];
				if (alpha(source) == 0) {
					out[index] = 0;
					continue;
				}

				int tile = palette[Math.min(tilesX - 1, x / FACE) + tileRow * tilesX];
				Face face = faces.get(tile);
				// Each tile reads the face from its own corner, so a uniform
				// floor does not stamp the same 16x16 square four times over.
				int offsetX = (tile * 5) % FACE;
				int offsetY = (tile * 7) % FACE;
				int texel = face.pixels()[((y + offsetY) % FACE) * FACE + (x + offsetX) % FACE];
				int sampled = alpha(texel) == 0 ? mean : texel;
				out[index] = lerpOpaque(source, scale(sampled, scales[tile]), camo);
			}
		}

		return out;
	}

	/// Two collages, one skin: `faces` paints everything, `regionFaces` paints only the
	/// texels that `region` marks with a `1`.
	///
	/// The reason is scale. A wall and the floor under it are different colours, and
	/// averaging both into one palette makes the mob uniformly dusty. The canon wants the
	/// floor on the legs and the walls on the body, and that needs two palettes rather than
	/// one. Both passes blend against the same original at the same `camo`, so the texels
	/// taken from the second one are exactly as faded as the rest.
	///
	/// `region` is indexed like `original`; `null` or an empty `regionFaces` means "no
	/// second pass", and the result is the plain single collage.
	static int[] paint(
			int[] original,
			int width,
			int height,
			List<Face> faces,
			List<Face> regionFaces,
			int[] region,
			float camo) {
		int[] out = paint(original, width, height, faces, camo);
		if (region == null || regionFaces.isEmpty()) {
			return out;
		}

		int[] accents = paint(original, width, height, regionFaces, camo);
		for (int i = 0; i < out.length && i < region.length; i++) {
			if (region[i] != 0) {
				out[i] = accents[i];
			}
		}
		return out;
	}

	/// Average colour of every face, weighted by how much that face matters.
	private static int weightedMean(List<Face> faces) {
		double[] sum = new double[3];
		double total = 0;
		for (Face face : faces) {
			for (int y = 0; y < FACE; y++) {
				for (int x = 0; x < FACE; x++) {
					int pixel = face.pixels()[y * FACE + x];
					double coverage = alpha(pixel) / 255.0;
					if (coverage <= 0.0) {
						continue;
					}
					double weight = face.weight() * coverage;
					sum[0] += red(pixel) * weight;
					sum[1] += green(pixel) * weight;
					sum[2] += blue(pixel) * weight;
					total += weight;
				}
			}
		}
		if (total <= 0.0) {
			return 0xFF808080;
		}
		return color(sum[0] / total, sum[1] / total, sum[2] / total);
	}

	/// Per-channel factor that drags one face toward the shared mean, so a
	/// stone face next to grass reads as the same scene instead of confetti.
	private static double[] scaleFor(Face face, int mean) {
		double[] sum = new double[3];
		double total = 0;
		for (int pixel : face.pixels()) {
			double coverage = alpha(pixel) / 255.0;
			if (coverage <= 0.0) {
				continue;
			}
			sum[0] += red(pixel) * coverage;
			sum[1] += green(pixel) * coverage;
			sum[2] += blue(pixel) * coverage;
			total += coverage;
		}
		double[] scale = {1.0, 1.0, 1.0};
		if (total <= 0.0) {
			return scale;
		}
		int[] average = {round(sum[0] / total), round(sum[1] / total), round(sum[2] / total)};
		int[] target = {red(mean), green(mean), blue(mean)};
		for (int channel = 0; channel < 3; channel++) {
			if (average[channel] <= 0) {
				continue;
			}
			scale[channel] = clamp((double) target[channel] / average[channel], MIN_SCALE, MAX_SCALE);
		}
		return scale;
	}

	/// Spreads the faces over the skin so a heavier sample takes more of it.
	private static int[] palette(List<Face> faces, int count) {
		double[] cumulative = new double[faces.size()];
		double running = 0;
		for (int i = 0; i < faces.size(); i++) {
			running += Math.max(1.0E-4, faces.get(i).weight());
			cumulative[i] = running;
		}

		int[] palette = new int[count];
		for (int tile = 0; tile < count; tile++) {
			double target = running * (tile + 0.5) / count;
			int index = 0;
			while (index < cumulative.length - 1 && cumulative[index] < target) {
				index++;
			}
			palette[tile] = index;
		}
		return palette;
	}

	/// Source-over of one tinted texel onto a tile, straight alpha, so a tinted
	/// overlay (grass on dirt) keeps what it does not cover.
	static void over(int[] pixels, int index, int argb, int tint) {
		int alpha = alpha(argb);
		if (alpha == 0) {
			return;
		}

		int red = red(argb) * red(tint) / 255;
		int green = green(argb) * green(tint) / 255;
		int blue = blue(argb) * blue(tint) / 255;

		int under = pixels[index];
		int underAlpha = alpha(under);
		if (underAlpha == 0) {
			pixels[index] = argb(alpha, red, green, blue);
			return;
		}

		float source = alpha / 255.0F;
		float rest = underAlpha / 255.0F * (1.0F - source);
		float total = source + rest;
		pixels[index] = argb(
				Math.round(total * 255.0F),
				Math.round((red * source + red(under) * rest) / total),
				Math.round((green * source + green(under) * rest) / total),
				Math.round((blue * source + blue(under) * rest) / total));
	}

	private static int scale(int pixel, double[] scale) {
		return color(red(pixel) * scale[0], green(pixel) * scale[1], blue(pixel) * scale[2]);
	}

	private static int lerpOpaque(int from, int to, float t) {
		return color(
				red(from) + (red(to) - red(from)) * t,
				green(from) + (green(to) - green(from)) * t,
				blue(from) + (blue(to) - blue(from)) * t);
	}

	private static int color(double r, double g, double b) {
		return 0xFF000000
				| clampByte(r) << 16
				| clampByte(g) << 8
				| clampByte(b);
	}

	private static int argb(int alpha, int r, int g, int b) {
		return (alpha & 0xFF) << 24 | clampByte(r) << 16 | clampByte(g) << 8 | clampByte(b);
	}

	private static int clampByte(double value) {
		return (int) Math.min(255.0, Math.max(0.0, Math.round(value)));
	}

	private static int round(double value) {
		return (int) Math.round(value);
	}

	private static int alpha(int argb) {
		return (argb >>> 24) & 0xFF;
	}

	private static int red(int argb) {
		return (argb >>> 16) & 0xFF;
	}

	private static int green(int argb) {
		return (argb >>> 8) & 0xFF;
	}

	private static int blue(int argb) {
		return argb & 0xFF;
	}

	private static double clamp(double value, double min, double max) {
		return Math.min(max, Math.max(min, value));
	}
}
