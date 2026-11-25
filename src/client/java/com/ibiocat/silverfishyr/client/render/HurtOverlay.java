package com.ibiocat.silverfishyr.client.render;

import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;

/// Vanilla's red flash, for a GeckoLib model.
///
/// A vanilla mob blinks red when it is hit: the renderer hands the hurt overlay to the
/// shader, and the overlay texture paints the texture red where it is opaque. GeckoLib
/// exposes the same slot as `getPackedOverlay`, and its default is
/// [OverlayTexture#NO_OVERLAY] — which is exactly why all three of our mobs took hits
/// without blinking. Dima, 25 Nov, on both floaters: "сделать, чтобы моб краснел, как
/// ванильные мобы, при получении удара".
///
/// `deathTime > 0` is included because vanilla does the same: a dying mob keeps the red
/// overlay for the whole death clip, which reads as "this one is finished".
public final class HurtOverlay {
	private HurtOverlay() {}

	public static int packedOverlay(LivingEntity entity) {
		return OverlayTexture.pack(0.0F, entity.hurtTime > 0 || entity.deathTime > 0);
	}
}
