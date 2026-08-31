package com.ibiocat.silverfishyr.registry;

import com.ibiocat.silverfishyr.Silverfishyr;
import com.ibiocat.silverfishyr.entity.SilverfishyrEntity;
import com.ibiocat.silverfishyr.entity.SilverfishyrSpit;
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
	public static final ResourceKey<EntityType<?>> SILVERFISHYR_KEY =
			ResourceKey.create(Registries.ENTITY_TYPE, Silverfishyr.id("silverfishyr"));

	public static final EntityType<SilverfishyrEntity> SILVERFISHYR = Registry.register(
			BuiltInRegistries.ENTITY_TYPE,
			SILVERFISHYR_KEY,
			// MONSTER so cave spawn uses the hostile cap; light is ignored in checkCaveSpawnRules.
			FabricEntityType.Builder.createMob(
							SilverfishyrEntity::new,
							MobCategory.MONSTER,
							mob -> mob.spawnPlacement(
									SpawnPlacementTypes.ON_GROUND,
									Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
									SilverfishyrEntity::checkCaveSpawnRules))
					// 1.0 wide so a mob flush to a wall is not already inside the next block.
					.sized(1.0f, 1.9f)
					.eyeHeight(1.55f)
					.clientTrackingRange(10)
					.build(SILVERFISHYR_KEY)
	);

	public static final ResourceKey<EntityType<?>> SILVERFISHYR_SPIT_KEY =
			ResourceKey.create(Registries.ENTITY_TYPE, Silverfishyr.id("silverfishyr_spit"));

	public static final EntityType<SilverfishyrSpit> SILVERFISHYR_SPIT = Registry.register(
			BuiltInRegistries.ENTITY_TYPE,
			SILVERFISHYR_SPIT_KEY,
			EntityType.Builder.<SilverfishyrSpit>of(SilverfishyrSpit::new, MobCategory.MISC)
					.sized(0.25f, 0.25f)
					.clientTrackingRange(4)
					.updateInterval(10)
					.build(SILVERFISHYR_SPIT_KEY)
	);

	private ModEntities() {}

	public static void initialize() {
		FabricDefaultAttributeRegistry.register(SILVERFISHYR, SilverfishyrEntity.createAttributes());
	}
}
