package com.ibiocat.silverfishyr.client.render;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/// Offline preview for [CamoPainter].
///
/// Builds the same 64x64 skin the mod builds, for a handful of biomes, and
/// writes it out at 8x so the result can be judged without launching the game:
///
///     java -cp out com.ibiocat.silverfishyr.client.render.CamoPreview <client.jar> <mod.jar> <outdir>
public final class CamoPreview {
	private static final int SCALE = 8;

	private CamoPreview() {}

	public static void main(String[] args) throws Exception {
		ImageIO.setUseCache(false);
		File clientJar = new File(args[0]);
		File modJar = new File(args[1]);
		File outDir = new File(args[2]);
		outDir.mkdirs();

		try (ZipFile client = new ZipFile(clientJar); ZipFile mod = new ZipFile(modJar)) {
			Textures textures = new Textures(client);
			int[] original = image(mod, "assets/silverfishyr/textures/entity/silverfishyr.png");

			int plains = 0x91BD59;
			int jungle = 0x59C93C;
			int savanna = 0xBFB755;
			int swamp = 0x6A7039;
			int foliagePlains = 0x77AB2F;
			int foliageJungle = 0x30BB0B;

			scenario(textures, original, outDir, "plains-grass",
					faces(textures.grassTop(plains), 9));
			scenario(textures, original, outDir, "jungle-grass",
					faces(textures.grassTop(jungle), 9));
			scenario(textures, original, outDir, "savanna-grass",
					faces(textures.grassTop(savanna), 9));
			scenario(textures, original, outDir, "swamp-grass",
					faces(textures.grassTop(swamp), 9));
			scenario(textures, original, outDir, "jungle-under-leaves",
					mix(textures.grassTop(jungle), 6, textures.leaves(foliageJungle), 3));
			scenario(textures, original, outDir, "grass-next-to-stone",
					mix(textures.grassTop(plains), 6, textures.block("stone"), 3));
			scenario(textures, original, outDir, "stone-cave",
					faces(textures.block("stone"), 9));
			scenario(textures, original, outDir, "snow",
					faces(textures.block("snow"), 9));
			scenario(textures, original, outDir, "sand-beach",
					faces(textures.block("sand"), 9));
			scenario(textures, original, outDir, "grass-with-flowers",
					mix(textures.grassTop(foliagePlains), 6, textures.block("short_grass"), 2));
		}
	}

	private static void scenario(Textures textures, int[] original, File outDir, String name, List<CamoPainter.Face> faces) throws IOException {
		int[] painted = CamoPainter.paint(original, 64, 64, faces, 1.0F);
		int[] faded = CamoPainter.paint(original, 64, 64, faces, 0.5F);

		BufferedImage sheet = new BufferedImage(64 * SCALE * 3, 64 * SCALE, BufferedImage.TYPE_INT_ARGB);
		draw(sheet, original, 0);
		draw(sheet, faded, 64 * SCALE);
		draw(sheet, painted, 64 * SCALE * 2);
		ImageIO.write(sheet, "png", new File(outDir, name + ".png"));

		System.out.printf("%-22s painted avg #%06X, original avg #%06X%n",
				name, average(painted), average(original));
	}

	private static void draw(BufferedImage sheet, int[] pixels, int offsetX) {
		for (int y = 0; y < 64; y++) {
			for (int x = 0; x < 64; x++) {
				int argb = pixels[y * 64 + x];
				for (int dy = 0; dy < SCALE; dy++) {
					for (int dx = 0; dx < SCALE; dx++) {
						sheet.setRGB(offsetX + x * SCALE + dx, y * SCALE + dy, argb);
					}
				}
			}
		}
	}

	private static int average(int[] pixels) {
		long r = 0;
		long g = 0;
		long b = 0;
		long n = 0;
		for (int pixel : pixels) {
			if ((pixel >>> 24) == 0) {
				continue;
			}
			r += (pixel >>> 16) & 0xFF;
			g += (pixel >>> 8) & 0xFF;
			b += pixel & 0xFF;
			n++;
		}
		return n == 0 ? 0 : (int) ((r / n) << 16 | (g / n) << 8 | (b / n));
	}

	/// The weights mirror what CamouflageTextures hands the painter: the floor
	/// ring closes in, so the nearest blocks matter most.
	private static List<CamoPainter.Face> faces(int[] face, int count) {
		List<CamoPainter.Face> faces = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			faces.add(new CamoPainter.Face(face.clone(), 6.0 / (1.0 + i / 3.0)));
		}
		return faces;
	}

	private static List<CamoPainter.Face> mix(int[] ground, int groundCount, int[] extra, int extraCount) {
		List<CamoPainter.Face> faces = faces(ground, groundCount);
		for (int i = 0; i < extraCount; i++) {
			faces.add(new CamoPainter.Face(extra.clone(), 2.0 / (1.0 + i)));
		}
		return faces;
	}

	private static int[] image(ZipFile jar, String entry) throws IOException {
		ZipEntry zipEntry = jar.getEntry(entry);
		if (zipEntry == null) {
			throw new IOException("missing " + entry);
		}
		try (InputStream stream = jar.getInputStream(zipEntry)) {
			BufferedImage buffered = ImageIO.read(new java.io.ByteArrayInputStream(stream.readAllBytes()));
			int[] pixels = new int[buffered.getWidth() * buffered.getHeight()];
			boolean hasAlpha = buffered.getColorModel().hasAlpha();
			for (int y = 0; y < buffered.getHeight(); y++) {
				for (int x = 0; x < buffered.getWidth(); x++) {
					int argb = buffered.getRGB(x, y);
					pixels[y * buffered.getWidth() + x] = hasAlpha ? argb : argb | 0xFF000000;
				}
			}
			return pixels;
		}
	}

	/// Vanilla sprite decoder: block textures live in the client jar.
	private static final class Textures {
		private final ZipFile jar;
		private final Map<String, int[]> cache = new HashMap<>();

		Textures(ZipFile jar) {
			this.jar = jar;
		}

		int[] block(String name) {
			try {
				return load("assets/minecraft/textures/block/" + name + ".png");
			} catch (IOException exception) {
				throw new IllegalStateException(exception);
			}
		}

		/// Grass top: grey-green mask, biome tint supplies the colour.
		int[] grassTop(int tint) {
			return tinted(block("grass_block_top"), tint);
		}

		/// Grass side: dirt with a tinted overlay on top of it.
		int[] grassSide(int tint) {
			int[] tile = block("grass_block_side").clone();
			int[] overlay = block("grass_block_side_overlay");
			for (int i = 0; i < tile.length; i++) {
				CamoPainter.over(tile, i, overlay[i], tint);
			}
			return tile;
		}

		int[] leaves(int tint) {
			return tinted(block("oak_leaves"), tint);
		}

		private int[] tinted(int[] pixels, int tint) {
			int[] out = new int[pixels.length];
			for (int i = 0; i < pixels.length; i++) {
				out[i] = tintedPixel(pixels[i], tint);
			}
			return out;
		}

		private static int tintedPixel(int argb, int tint) {
			int alpha = argb >>> 24;
			if (alpha == 0) {
				return 0;
			}
			int r = ((argb >>> 16) & 0xFF) * ((tint >>> 16) & 0xFF) / 255;
			int g = ((argb >>> 8) & 0xFF) * ((tint >>> 8) & 0xFF) / 255;
			int b = (argb & 0xFF) * (tint & 0xFF) / 255;
			return alpha << 24 | r << 16 | g << 8 | b;
		}

		private int[] load(String entry) throws IOException {
			int[] cached = cache.get(entry);
			if (cached != null) {
				return cached;
			}
			int[] loaded = image(jar, entry);
			cache.put(entry, loaded);
			return loaded;
		}
	}
}
