package com.ibiocat.silverfishyr.client.render;

import com.geckolib.constant.DefaultAnimations;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;
import com.ibiocat.silverfishyr.entity.SilverfishyrEntity;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.jspecify.annotations.Nullable;

/// GeckoLib renderer for the Silverfishyr entity.
///
/// Camouflage is a texture swap, not alpha: nearby block skins are captured in
/// [CamouflageTextures] and read back from the render state by [SilverfishyrModel].
public class SilverfishyrRenderer extends GeoEntityRenderer<SilverfishyrEntity, LivingEntityRenderState> {
	public SilverfishyrRenderer(EntityRendererProvider.Context context) {
		super(context, new SilverfishyrModel());
	}

	@Override
	public void addRenderData(SilverfishyrEntity animatable, @Nullable Void relatedObject, LivingEntityRenderState renderState, float partialTick) {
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

	@Override
	public int getPackedOverlay(SilverfishyrEntity animatable, @Nullable Void relatedObject, float partialTick, float whiteOverlayProgress) {
		return HurtOverlay.packedOverlay(animatable);
	}
}
