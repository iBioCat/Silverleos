package com.ibiocat.silverfishyr.client;

import com.ibiocat.silverfishyr.Silverfishyr;
import com.ibiocat.silverfishyr.client.config.SilverfishyrConfigScreen;
import com.ibiocat.silverfishyr.client.hud.ModVersionHud;
import com.ibiocat.silverfishyr.client.render.HollyphantRenderer;
import com.ibiocat.silverfishyr.client.render.IonicRenderer;
import com.ibiocat.silverfishyr.client.render.ItchCrawlerLayer;
import com.ibiocat.silverfishyr.client.render.SilverfishyrRenderer;
import com.ibiocat.silverfishyr.client.upload.ScreenshotUploader;
import com.ibiocat.silverfishyr.registry.ModEntities;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.EntityType;
import org.lwjgl.glfw.GLFW;

/// Client entrypoint: mob renderers, the itch-crawler layer on players, the version stamp
/// in the corner of the HUD and the settings screen.
public class SilverfishyrClient implements ClientModInitializer {
	/// The settings screen key. F9 is already the site screenshot, and K is unbound in
	/// vanilla, so the two mod keys do not fight over anything.
	private static KeyMapping settingsKey;

	@Override
	public void onInitializeClient() {
		EntityRenderers.register(ModEntities.SILVERFISHYR, SilverfishyrRenderer::new);
		EntityRenderers.register(ModEntities.SILVERFISHYR_SPIT, ThrownItemRenderer::new);
		EntityRenderers.register(ModEntities.IONIC, IonicRenderer::new);
		EntityRenderers.register(ModEntities.HOLLYPHANT, HollyphantRenderer::new);

		HudElementRegistry.addLast(Silverfishyr.id("hud/mod_version"), ModVersionHud.fromMetadata());

		// F9 по умолчанию: кадр уходит на сайт, копия остаётся в screenshots/silverfishyr.
		ScreenshotUploader.initialize();

		settingsKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.silverfishyr.settings",
				InputConstants.Type.KEYSYM,
				GLFW.GLFW_KEY_K,
				KeyMapping.Category.MISC));

		// A key mapping only collects presses while no other screen is open, so the chat
		// or the inventory cannot pop this up by accident mid-typing.
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (settingsKey.consumeClick()) {
				SilverfishyrConfigScreen.open(client);
			}
		});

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
