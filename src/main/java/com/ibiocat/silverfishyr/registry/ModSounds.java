package com.ibiocat.silverfishyr.registry;

import com.ibiocat.silverfishyr.Silverfishyr;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;

/// Sound events for the three mobs.
///
/// These are **placeholders**: the ogg files behind them are synthesised by
/// `tools/make-placeholder-sounds.py`, not recorded by the artist. The point is that the
/// code already asks for `silverfishyr_spit` and friends, so replacing the file with
/// Dima's recording needs no Java change at all — only `sounds.json` keeps pointing at
/// the same id.
///
/// Vanilla sounds stay where they read right: the Silverfishyr's ambient, hurt, death and
/// step are still the silverfish's own, and so are the death sounds of the two floaters.
public final class ModSounds {
	public static final SoundEvent SILVERFISHYR_REVEAL = register("silverfishyr_reveal");
	public static final SoundEvent SILVERFISHYR_SPIT = register("silverfishyr_spit");
	public static final SoundEvent SILVERFISHYR_CLAW = register("silverfishyr_claw");
	public static final SoundEvent IONIC_GAS = register("ionic_gas");
	public static final SoundEvent IONIC_SCREAM = register("ionic_scream");
	public static final SoundEvent HOLLYPHANT_CAST = register("hollyphant_cast");
	public static final SoundEvent HOLLYPHANT_CRY = register("hollyphant_cry");

	private ModSounds() {}

	/// Touching the fields is what puts the entries into the registry, so this runs from
	/// the mod initialiser before any mob can make a noise.
	public static void initialize() {
		SILVERFISHYR_REVEAL.getRange(1.0F);
	}

	private static SoundEvent register(String name) {
		ResourceKey<SoundEvent> key = ResourceKey.create(Registries.SOUND_EVENT, Silverfishyr.id(name));
		return Registry.register(BuiltInRegistries.SOUND_EVENT, key, SoundEvent.createVariableRangeEvent(Silverfishyr.id(name)));
	}
}
