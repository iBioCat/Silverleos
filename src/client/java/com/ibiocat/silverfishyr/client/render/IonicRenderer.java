package com.ibiocat.silverfishyr.client.render;

import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.ibiocat.silverfishyr.Silverfishyr;
import com.ibiocat.silverfishyr.entity.IonicEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/// GeckoLib renderer for Ionic (Ионик).
///
/// [DefaultedEntityGeoModel] resolves from the base id `silverfishyr:ionic`:
///   - `assets/silverfishyr/geckolib/models/entity/ionic.geo.json`
///   - `assets/silverfishyr/geckolib/animations/entity/ionic.animation.json`
///   - `assets/silverfishyr/textures/entity/ionic.png`
public class IonicRenderer extends GeoEntityRenderer<IonicEntity, LivingEntityRenderState> {
	public IonicRenderer(EntityRendererProvider.Context context) {
		super(context, new DefaultedEntityGeoModel<>(Silverfishyr.id("ionic")));
	}
}
