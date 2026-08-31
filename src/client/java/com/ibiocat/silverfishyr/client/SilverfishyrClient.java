package com.ibiocat.silverfishyr.client;

import com.ibiocat.silverfishyr.client.render.SilverfishyrRenderer;
import com.ibiocat.silverfishyr.registry.ModEntities;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;

/// Client entrypoint: binds the Silverfishyr entity to its GeckoLib renderer.
public class SilverfishyrClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		EntityRenderers.register(ModEntities.SILVERFISHYR, SilverfishyrRenderer::new);
		EntityRenderers.register(ModEntities.SILVERFISHYR_SPIT, ThrownItemRenderer::new);
	}
}
