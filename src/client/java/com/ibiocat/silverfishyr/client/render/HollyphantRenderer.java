package com.ibiocat.silverfishyr.client.render;

import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.ibiocat.silverfishyr.Silverfishyr;
import com.ibiocat.silverfishyr.entity.HollyphantEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/// GeckoLib renderer for Hollyphant (Святослоник).
///
/// [DefaultedEntityGeoModel] resolves from the base id `silverfishyr:hollyphant`:
///   - `assets/silverfishyr/geckolib/models/entity/hollyphant.geo.json`
///   - `assets/silverfishyr/geckolib/animations/entity/hollyphant.animation.json`
///   - `assets/silverfishyr/textures/entity/hollyphant.png`
public class HollyphantRenderer extends GeoEntityRenderer<HollyphantEntity, LivingEntityRenderState> {
	public HollyphantRenderer(EntityRendererProvider.Context context) {
		super(context, new DefaultedEntityGeoModel<>(Silverfishyr.id("hollyphant")));
		// The holy elephant is light itself, not a mob with glowing eyes, so the whole
		// silhouette is emissive — no hand-drawn mask to keep in sync with the skin.
		this.withRenderLayer(new FullBodyGlowLayer<>(this));
	}

	@Override
	public int getPackedOverlay(HollyphantEntity animatable, Void relatedObject, float partialTick, float whiteOverlayProgress) {
		return HurtOverlay.packedOverlay(animatable);
	}
}
