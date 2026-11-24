package com.ibiocat.silverfishyr.client.render;

import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;
import com.ibiocat.silverfishyr.entity.IonicEntity;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/// GeckoLib renderer for Ionic (Ионик).
///
/// Geometry and animation come from `silverfishyr:ionic` as before; the skin is chosen by
/// [IonicGeoModel] from the variant this renderer copies into the render state.
public class IonicRenderer extends GeoEntityRenderer<IonicEntity, LivingEntityRenderState> {
	public IonicRenderer(EntityRendererProvider.Context context) {
		super(context, new IonicGeoModel());
		// A gas cloud that glows: the whole skin goes emissive, no mask to draw per variant.
		this.withRenderLayer(new FullBodyGlowLayer<>(this));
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

	@Override
	public void adjustRenderPose(RenderPassInfo<LivingEntityRenderState> pass) {
		super.adjustRenderPose(pass);
		// Dima's Ionic faces +Z: the arms and the feet stick out forward, the tail leans back.
		// GeckoLib treats -Z as forward (same grab as the Silverfishyr geo facing -X), so the
		// silhouette was right but the mob drifted tail-first. 180° turns the face into the
		// direction of travel; a rigid turn cannot break the walk pose, which is authored
		// relative to the model's own front.
		pass.poseStack().mulPose(Axis.YP.rotationDegrees(180.0F));
	}
}
