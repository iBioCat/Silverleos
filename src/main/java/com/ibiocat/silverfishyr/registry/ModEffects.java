package com.ibiocat.silverfishyr.registry;

import com.ibiocat.silverfishyr.Silverfishyr;
import com.ibiocat.silverfishyr.effect.CorrosionEffect;
import com.ibiocat.silverfishyr.effect.ItchEffect;
import com.ibiocat.silverfishyr.effect.SuffocationEffect;
import com.ibiocat.silverfishyr.effect.UpliftEffect;
import com.ibiocat.silverfishyr.effect.VenomEffect;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffect;

/// Status effects. Holders are what [MobEffectInstance] wants in 26.x.
///
/// The three gas effects belong to the Ionic variants and share one shape: a magic-damage
/// tick on an interval, with the difference carried by the interval and by whether the
/// effect is allowed to kill.
public final class ModEffects {
	public static final ResourceKey<MobEffect> ITCH_KEY =
			ResourceKey.create(Registries.MOB_EFFECT, Silverfishyr.id("itch"));

	public static final Holder<MobEffect> ITCH = Registry.registerForHolder(
			BuiltInRegistries.MOB_EFFECT,
			ITCH_KEY,
			new ItchEffect()
	);

	public static final ResourceKey<MobEffect> SUFFOCATION_KEY =
			ResourceKey.create(Registries.MOB_EFFECT, Silverfishyr.id("suffocation"));

	public static final Holder<MobEffect> SUFFOCATION = Registry.registerForHolder(
			BuiltInRegistries.MOB_EFFECT,
			SUFFOCATION_KEY,
			new SuffocationEffect()
	);

	public static final ResourceKey<MobEffect> VENOM_KEY =
			ResourceKey.create(Registries.MOB_EFFECT, Silverfishyr.id("venom"));

	public static final Holder<MobEffect> VENOM = Registry.registerForHolder(
			BuiltInRegistries.MOB_EFFECT,
			VENOM_KEY,
			new VenomEffect()
	);

	public static final ResourceKey<MobEffect> CORROSION_KEY =
			ResourceKey.create(Registries.MOB_EFFECT, Silverfishyr.id("corrosion"));

	public static final Holder<MobEffect> CORROSION = Registry.registerForHolder(
			BuiltInRegistries.MOB_EFFECT,
			CORROSION_KEY,
			new CorrosionEffect()
	);

	/// The Hollyphant's lift. Unlike the gas trio it is not a damage tick: it moves the
	/// player, so it lives in its own class rather than in a parameterised one.
	public static final ResourceKey<MobEffect> UPLIFT_KEY =
			ResourceKey.create(Registries.MOB_EFFECT, Silverfishyr.id("uplift"));

	public static final Holder<MobEffect> UPLIFT = Registry.registerForHolder(
			BuiltInRegistries.MOB_EFFECT,
			UPLIFT_KEY,
			new UpliftEffect()
	);

	private ModEffects() {}

	public static void initialize() {
		// Touch the holders so the registry entries exist before entities apply them.
		ITCH.value();
		SUFFOCATION.value();
		VENOM.value();
		CORROSION.value();
		UPLIFT.value();
	}
}
