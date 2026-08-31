package com.ibiocat.silverfishyr;

import com.ibiocat.silverfishyr.registry.ModEffects;
import com.ibiocat.silverfishyr.registry.ModEntities;
import com.ibiocat.silverfishyr.registry.ModItems;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.MobCategory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/// Common entrypoint for the Silverfishyr mod.
///
/// Silverfishyr (Чешуйник) is an ancient, chameleon-like cave dweller built for
/// ModJam 2026 - Echoes of the Past.
public class Silverfishyr implements ModInitializer {
	public static final String MOD_ID = "silverfishyr";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	/// Builds an [Identifier] inside this mod's namespace.
	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		ModEffects.initialize();
		ModEntities.initialize();
		ModItems.initialize();
		registerSpawns();

		LOGGER.info("Silverfishyr stirs in the deep dark...");
	}

	/// Rare solitary cave spawn. Weight 5 is in the witch/enderman ballpark.
	/// Mountain peaks (Y > 300) are a separate pass.
	private static void registerSpawns() {
		BiomeModifications.addSpawn(
				BiomeSelectors.foundInOverworld(),
				MobCategory.MONSTER,
				ModEntities.SILVERFISHYR,
				5,
				1,
				1);
	}
}
