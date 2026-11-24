package com.ibiocat.silverfishyr.client;

import com.ibiocat.silverfishyr.Silverfishyr;
import com.ibiocat.silverfishyr.client.hud.ModVersionHud;
import com.ibiocat.silverfishyr.client.render.HollyphantRenderer;
import com.ibiocat.silverfishyr.client.render.IonicRenderer;
import com.ibiocat.silverfishyr.client.render.ItchCrawlerLayer;
import com.ibiocat.silverfishyr.client.render.SilverfishyrRenderer;
import com.ibiocat.silverfishyr.client.upload.ScreenshotUploader;
import com.ibiocat.silverfishyr.registry.ModEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.EntityType;

/// Client entrypoint: mob renderers, the itch-crawler layer on players, and the
/// version stamp in the corner of the HUD.
public class SilverfishyrClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		EntityRenderers.register(ModEntities.SILVERFISHYR, SilverfishyrRenderer::new);
		EntityRenderers.register(ModEntities.SILVERFISHYR_SPIT, ThrownItemRenderer::new);
		EntityRenderers.register(ModEntities.IONIC, IonicRenderer::new);
		EntityRenderers.register(ModEntities.HOLLYPHANT, HollyphantRenderer::new);

		HudElementRegistry.addLast(Silverfishyr.id("hud/mod_version"), ModVersionHud.fromMetadata());

		// F9 по умолчанию: кадр уходит на сайт, копия остаётся в screenshots/silverfishyr.
		ScreenshotUploader.initialize();

		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (entityType != EntityType.PLAYER) {
				return;
			}
			@SuppressWarnings("unchecked")
			RenderLayerParent<AvatarRenderState, PlayerModel> parent =
					(RenderLayerParent<AvatarRenderState, PlayerModel>) renderer;
			helper.register(new ItchCrawlerLayer(parent));
		});
	}
}
