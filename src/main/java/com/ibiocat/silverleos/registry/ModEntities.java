package com.ibiocat.silverleos.registry;

import com.ibiocat.silverleos.Silverleos;
import com.ibiocat.silverleos.entity.SilverleosEntity;
import com.ibiocat.silverleos.entity.SilverleosSpit;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.level.levelgen.Heightmap;

/// Holder and registration point for this mod's [EntityType]s.
public final class ModEntities {
	public static final ResourceKey<EntityType<?>> SILVERLEOS_KEY =
			ResourceKey.create(Registries.ENTITY_TYPE, Silverleos.id("silverleos"));

	public static final EntityType<SilverleosEntity> SILVERLEOS = Registry.register(
			BuiltInRegistries.ENTITY_TYPE,
			SILVERLEOS_KEY,
			// MONSTER so cave spawn uses the hostile cap; light is ignored in checkCaveSpawnRules.
			FabricEntityType.Builder.createMob(
							SilverleosEntity::new,
							MobCategory.MONSTER,
							mob -> mob.spawnPlacement(
									SpawnPlacementTypes.ON_GROUND,
									Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
									SilverleosEntity::checkCaveSpawnRules))
					// 1.0 wide so a mob flush to a wall is not already inside the next block.
					.sized(1.0f, 1.9f)
					.eyeHeight(1.55f)
					.clientTrackingRange(10)
					.build(SILVERLEOS_KEY)
	);

	public static final ResourceKey<EntityType<?>> SILVERLEOS_SPIT_KEY =
			ResourceKey.create(Registries.ENTITY_TYPE, Silverleos.id("silverleos_spit"));

	public static final EntityType<SilverleosSpit> SILVERLEOS_SPIT = Registry.register(
			BuiltInRegistries.ENTITY_TYPE,
			SILVERLEOS_SPIT_KEY,
			EntityType.Builder.<SilverleosSpit>of(SilverleosSpit::new, MobCategory.MISC)
					.sized(0.25f, 0.25f)
					.clientTrackingRange(4)
					.updateInterval(10)
					.build(SILVERLEOS_SPIT_KEY)
	);

	private ModEntities() {}

	public static void initialize() {
		FabricDefaultAttributeRegistry.register(SILVERLEOS, SilverleosEntity.createAttributes());
	}
}
