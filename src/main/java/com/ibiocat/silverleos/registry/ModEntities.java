package com.ibiocat.silverleos.registry;

import com.ibiocat.silverleos.Silverleos;
import com.ibiocat.silverleos.entity.SilverleosEntity;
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
					.sized(1.2f, 1.9f)
					.eyeHeight(1.55f)
					.clientTrackingRange(10)
					.build(SILVERLEOS_KEY)
	);

	private ModEntities() {}

	public static void initialize() {
		FabricDefaultAttributeRegistry.register(SILVERLEOS, SilverleosEntity.createAttributes());
	}
}
