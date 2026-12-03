package com.ibiocat.silverfishyr;

import com.ibiocat.silverfishyr.config.SilverfishyrConfig;
import com.ibiocat.silverfishyr.registry.ModEffects;
import com.ibiocat.silverfishyr.registry.ModEntities;
import com.ibiocat.silverfishyr.registry.ModItems;
import com.ibiocat.silverfishyr.registry.ModSounds;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biomes;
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
		ModSounds.initialize();
		ModEntities.initialize();
		ModItems.initialize();
		// After the registry, before anything can ask whether a mob may spawn: the config
		// fills its cache from `ModEntities.mobs()` and logs which switches are off.
		SilverfishyrConfig.load();
		registerSpawns();

		LOGGER.info("Silverfishyr stirs in the deep dark...");
	}

	/// Rare solitary cave spawn for the Silverfishyr, the Ionic's two-tier home
	/// (always on a swamp, a rare sight anywhere else) and the Hollyphant's daytime
	/// mountains, flower forests and jungles.
	private static void registerSpawns() {
		BiomeModifications.addSpawn(
				BiomeSelectors.foundInOverworld(),
				MobCategory.MONSTER,
				ModEntities.SILVERFISHYR,
				5,
				1,
				1);

		// Canon: the swamp is where an Ionic is guaranteed, everywhere else it is rare.
		BiomeModifications.addSpawn(
				BiomeSelectors.includeByKey(Biomes.SWAMP, Biomes.MANGROVE_SWAMP),
				MobCategory.CREATURE,
				ModEntities.IONIC,
				20,
				1,
				2);
		// Caves, mountains and forests share this one entry: the biome list cannot tell a
		// cave from the surface, so the spawn rules in IonicEntity do the light and space work.
		BiomeModifications.addSpawn(
				BiomeSelectors.foundInOverworld().and(
						BiomeSelectors.excludeByKey(Biomes.SWAMP, Biomes.MANGROVE_SWAMP)),
				MobCategory.CREATURE,
				ModEntities.IONIC,
				2,
				1,
				2);

		// Canon: "в Горах часто, в пестрых лесах, в Джунглях". The day and density checks
		// live in HollyphantEntity, so all three entries can share the same rules.
		BiomeModifications.addSpawn(
				BiomeSelectors.tag(BiomeTags.IS_MOUNTAIN),
				MobCategory.CREATURE,
				ModEntities.HOLLYPHANT,
				10,
				1,
				1);
		BiomeModifications.addSpawn(
				BiomeSelectors.includeByKey(Biomes.FLOWER_FOREST),
				MobCategory.CREATURE,
				ModEntities.HOLLYPHANT,
				6,
				1,
				1);
		BiomeModifications.addSpawn(
				BiomeSelectors.tag(BiomeTags.IS_JUNGLE),
				MobCategory.CREATURE,
				ModEntities.HOLLYPHANT,
				6,
				1,
				1);
	}
}
