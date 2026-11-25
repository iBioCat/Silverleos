package com.ibiocat.silverfishyr.client.render;

import com.ibiocat.silverfishyr.Silverfishyr;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;

/// Which texels of the Silverfishyr skin belong to a leg.
///
/// The camouflage wants the floor on the legs and the walls on the body. That split is not
/// a property of the texture: the mob is sixty-four bones with hand-packed per-face UV
/// rectangles, so leg and body texels interleave across the atlas instead of dividing it
/// down the middle. [CamoPainter] cannot guess it, and parsing the model here would mean
/// pulling geo JSON apart on the render thread.
///
/// So the split is baked once by `tools/make-camo-regions.py` from the model into a 64x64
/// mask — white where a leg bone owns the texel — and this reads that as an ordinary
/// texture. Nothing on this side understands bones, and the mask can be corrected by hand
/// if a bone gets renamed without anyone re-running the script.
///
/// Loaded once and kept: the file does not change while the game runs. A missing file is
/// not an error — camouflage then stays the single flat collage it was before.
final class CamoRegions {
	private static final Identifier MASK =
			Silverfishyr.id("textures/entity/silverfishyr_camo_regions.png");

	private static @Nullable int[] legs;
	private static boolean loaded;
	private static boolean warned;

	private CamoRegions() {}

	/// `1` for every texel the legs own, `null` when the mask could not be read.
	///
	/// Not thread-safe on purpose: it is only ever called from the render thread, and the
	/// alternative (a volatile one-time publish) buys nothing for a value that is read
	/// once per rebuilt skin.
	static @Nullable int[] legs() {
		if (!loaded) {
			loaded = true;
			legs = load();
		}
		return legs;
	}

	private static @Nullable int[] load() {
		try (InputStream stream = Minecraft.getInstance().getResourceManager().open(MASK)) {
			NativeImage image = NativeImage.read(stream);
			int width = image.getWidth();
			int height = image.getHeight();
			int[] mask = new int[width * height];
			for (int y = 0; y < height; y++) {
				for (int x = 0; x < width; x++) {
					// The file is a mask, not an overlay: white means a leg, and the alpha
					// channel is ignored because an editor may well save it fully opaque.
					mask[y * width + x] = ((image.getPixel(x, y) >>> 16) & 0xFF) > 0x7F ? 1 : 0;
				}
			}
			image.close();
			return mask;
		} catch (IOException exception) {
			if (!warned) {
				warned = true;
				Silverfishyr.LOGGER.warn(
						"No camouflage region mask; the skin stays one flat collage", exception);
			}
			return null;
		}
	}
}
