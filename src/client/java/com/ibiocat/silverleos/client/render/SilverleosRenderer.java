package com.ibiocat.silverleos.client.render;

import com.geckolib.constant.DefaultAnimations;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;
import com.ibiocat.silverleos.entity.SilverleosEntity;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.jspecify.annotations.Nullable;

/// GeckoLib renderer for the Silverleos entity.
///
/// Camouflage is a texture swap, not alpha: nearby block skins are captured in
/// [CamouflageTextures] and read back from the render state by [SilverleosModel].
public class SilverleosRenderer extends GeoEntityRenderer<SilverleosEntity, LivingEntityRenderState> {
	public SilverleosRenderer(EntityRendererProvider.Context context) {
		super(context, new SilverleosModel());
	}

	@Override
	public void addRenderData(SilverleosEntity animatable, @Nullable Void relatedObject, LivingEntityRenderState renderState, float partialTick) {
		((GeoRenderState) renderState).addGeckolibData(
				CamouflageTextures.TEXTURE_TICKET,
				CamouflageTextures.textureFor(animatable));
	}

	@Override
	public void adjustRenderPose(RenderPassInfo<LivingEntityRenderState> pass) {
		super.adjustRenderPose(pass);
		// Dima's geo faces -X (head at negative X). GeckoLib treats -Z as forward.
		// -90° aligned the silhouette but sent the mob walking backwards; +90° is the
		// direction that matches pathfinding.
		pass.poseStack().mulPose(Axis.YP.rotationDegrees(90.0F));
	}

	@Override
	public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> pass, BoneSnapshots bones) {
		DefaultAnimations.hardcodedHeadRotation(pass, bones, "head");
	}
}
