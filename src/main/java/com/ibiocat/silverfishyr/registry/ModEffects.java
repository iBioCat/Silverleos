package com.ibiocat.silverfishyr.registry;

import com.ibiocat.silverfishyr.Silverfishyr;
import com.ibiocat.silverfishyr.effect.ItchEffect;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffect;

/// Status effects. Holders are what [MobEffectInstance] wants in 26.x.
public final class ModEffects {
	public static final ResourceKey<MobEffect> ITCH_KEY =
			ResourceKey.create(Registries.MOB_EFFECT, Silverfishyr.id("itch"));

	public static final Holder<MobEffect> ITCH = Registry.registerForHolder(
			BuiltInRegistries.MOB_EFFECT,
			ITCH_KEY,
			new ItchEffect()
	);

	private ModEffects() {}

	public static void initialize() {
		// Touch the holder so the registry entry exists before entities apply it.
		ITCH.value();
	}
}
