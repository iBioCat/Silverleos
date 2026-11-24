package com.ibiocat.silverfishyr.client.render;

import com.geckolib.animatable.GeoAnimatable;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.GeoRenderer;
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;
import net.minecraft.resources.Identifier;

/// Emissive pass that re-glows the mob's **own** skin instead of a separate mask.
///
/// [AutoGlowingGeoLayer] looks for a second file next to the skin — it rewrites
/// `textures/entity/ionic.png` into `textures/entity/ionic_glowmask.png`. That is the right
/// tool for a mob with glowing eyes and nothing else, but Ionic has three skins (one per gas)
/// and every one of them would need a hand-drawn mask kept in sync with the base.
///
/// Here the base texture is handed back unchanged, so the whole silhouette lights up. That
/// is the intent for creatures that *are* light: the Ionic is a gas cloud, the Hollyphant is
/// a holy beast. The pass runs at full brightness (`AutoGlowingGeoLayer.getBrightness` is
/// 0xF00000) and ignores world lighting, so in a cave the mob reads as a lamp while in
/// daylight it looks exactly like before — translucent blending over the same texels adds no
/// wash.
public class FullBodyGlowLayer<T extends GeoAnimatable, O, R extends GeoRenderState>
		extends AutoGlowingGeoLayer<T, O, R> {
	public FullBodyGlowLayer(GeoRenderer<T, O, R> renderer) {
		super(renderer);
	}

	@Override
	protected Identifier getTextureResource(R renderState) {
		// The renderer already knows which skin belongs to this render state — for the Ionic
		// that is the variant texture the model picked, not a fixed path.
		return this.getRenderer().getTextureLocation(renderState);
	}
}
