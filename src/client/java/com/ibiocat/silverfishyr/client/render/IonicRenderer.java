package com.ibiocat.silverfishyr.client.render;

import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import com.ibiocat.silverfishyr.entity.IonicEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/// GeckoLib renderer for Ionic (Ионик).
///
/// Geometry and animation come from `silverfishyr:ionic` as before; the skin is chosen by
/// [IonicGeoModel] from the variant this renderer copies into the render state.
public class IonicRenderer extends GeoEntityRenderer<IonicEntity, LivingEntityRenderState> {
	public IonicRenderer(EntityRendererProvider.Context context) {
		super(context, new IonicGeoModel());
	}

	@Override
	public void captureDefaultRenderState(
			IonicEntity animatable,
			Void relatedObject,
			LivingEntityRenderState renderState,
			float partialTick) {
		super.captureDefaultRenderState(animatable, relatedObject, renderState, partialTick);
		// The render state is what survives into the render pass; the entity itself is not
		// guaranteed to be around by then, so the variant has to travel with the state.
		if (renderState instanceof GeoRenderState geoState) {
			geoState.addGeckolibData(IonicGeoModel.VARIANT, animatable.getVariant().ordinal());
		}
	}
}
