package com.ibiocat.silverfishyr.registry;

import com.ibiocat.silverfishyr.Silverfishyr;
import com.ibiocat.silverfishyr.config.SilverfishyrConfig;
import com.ibiocat.silverfishyr.entity.HollyphantEntity;
import com.ibiocat.silverfishyr.entity.IonicEntity;
import com.ibiocat.silverfishyr.entity.SilverfishyrEntity;
import com.ibiocat.silverfishyr.entity.SilverfishyrSpit;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementType;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/// Holder and registration point for this mod's [EntityType]s.
///
/// Each mob is described by a [MobSpec] and handed to [#registerMob(MobSpec)], because
/// the four types were otherwise four copies of the same fifteen lines: build the key,
/// open the builder, size it, bolt on a spawn rule, register, then separately register
/// the attributes and hope the two lists stay in step. A fifth mob now costs one spec.
///
/// Two different things are registered here on purpose. A mob needs a spawn placement
/// and an attribute set; a projectile needs neither, so it goes through the plainer
/// [#register(String, EntityType.Builder)]. Both still funnel into one place that knows
/// how this mod names things.
public final class ModEntities {

	/// Attributes have to be registered through [FabricDefaultAttributeRegistry], not on
	/// the type builder, so they are collected while the specs run and flushed together by
	/// [#initialize()]. Declared first: static initialisers run in textual order, and the
	/// specs below add to it.
	private static final List<Runnable> ATTRIBUTE_REGISTRATIONS = new ArrayList<>();

	public static final EntityType<SilverfishyrEntity> SILVERFISHYR = registerMob(
			new MobSpec<>(SilverfishyrEntity::new, "silverfishyr", MobCategory.MONSTER)
					// MONSTER so the cave spawn uses the hostile cap; the canon says light does
					// not decide whether it spawns, and checkMobSpawnRules never looks at it.
					// 1.0 wide so a mob flush to a wall is not already inside the next block.
					.sized(1.0f, 1.9f)
					.eyeHeight(1.55f)
					.spawnRules(SilverfishyrEntity::checkCaveSpawnRules)
					.attributes(SilverfishyrEntity::createAttributes));

	/// Thrown spit. Not a mob: no attributes, no spawn placement, so it skips [MobSpec].
	public static final EntityType<SilverfishyrSpit> SILVERFISHYR_SPIT = register(
			"silverfishyr_spit",
			EntityType.Builder.<SilverfishyrSpit>of(SilverfishyrSpit::new, MobCategory.MISC)
					.sized(0.25f, 0.25f)
					.clientTrackingRange(4)
					.updateInterval(10));

	/// Ionic (Ионик): neutral floating gas. CREATURE, not MONSTER — it ignores the player
	/// until provoked, so it should not eat the hostile spawn cap.
	public static final EntityType<IonicEntity> IONIC = registerMob(
			new MobSpec<>(IonicEntity::new, "ionic", MobCategory.CREATURE)
					.sized(0.9f, 1.8f)
					.eyeHeight(1.5f)
					.spawnRules(IonicEntity::checkIonicSpawnRules)
					.attributes(IonicEntity::createAttributes));

	/// Hollyphant (Святослоник): neutral floating holy elephant. CREATURE for the same
	/// reason as the Ionic; the daytime and crowd checks live in its spawn rules.
	public static final EntityType<HollyphantEntity> HOLLYPHANT = registerMob(
			new MobSpec<>(HollyphantEntity::new, "hollyphant", MobCategory.CREATURE)
					.sized(1.4f, 1.6f)
					.eyeHeight(1.3f)
					.spawnRules(HollyphantEntity::checkHollyphantSpawnRules)
					.attributes(HollyphantEntity::createAttributes));

	private ModEntities() {}

	/// Every mob this mod registers, in the order the settings screen lists them.
	///
	/// The spit is missing on purpose: it is a projectile, not a mob, so it has no spawn
	/// rules to switch off and no place in a list of mobs. The config file's defaults and
	/// the screen both come from here, so adding a mob does not mean remembering three
	/// places instead of one.
	public static List<EntityType<?>> mobs() {
		return List.of(SILVERFISHYR, IONIC, HOLLYPHANT);
	}

	/// Registers the attributes collected by every spec above.
	///
	/// Cleared afterwards so a second call is a no-op: registering an attribute set twice
	/// would be harmless today, but silently so, and the next person to call this should
	/// not have to guess whether it is safe.
	public static void initialize() {
		for (Runnable registration : ATTRIBUTE_REGISTRATIONS) {
			registration.run();
		}
		ATTRIBUTE_REGISTRATIONS.clear();
	}

	/// Builds and registers the type, then queues its attributes for [#initialize()].
	private static <T extends Mob> EntityType<T> registerMob(MobSpec<T> spec) {
		// The config switch wraps every mob's own rules here instead of in the entity
		// classes: one place to remember, and a fifth mob cannot be added without it.
		SpawnPlacements.SpawnPredicate<T> spawnRules = gated(spec.spawnRules);

		EntityType.Builder<T> builder = FabricEntityType.Builder
				.createMob(spec.factory, spec.category,
						mob -> mob.spawnPlacement(spec.placement, spec.heightmap, spawnRules))
				.sized(spec.width, spec.height)
				.clientTrackingRange(spec.trackingRange);
		// Left alone when unset, so the vanilla `height * 0.85` heuristic still applies.
		if (spec.eyeHeight > 0.0f) {
			builder = builder.eyeHeight(spec.eyeHeight);
		}

		EntityType<T> type = register(spec.name, builder);
		if (spec.attributes != null) {
			Supplier<AttributeSupplier.Builder> attributes = spec.attributes;
			ATTRIBUTE_REGISTRATIONS.add(() -> {
				FabricDefaultAttributeRegistry.register(type, attributes.get());
				// A mob whose attributes never made it to the registry does not fail here:
				// it fails the first time one spawns, in the middle of a world, as a crash
				// from `LivingEntity`'s constructor. Ask now, while the answer is cheap.
				if (!DefaultAttributes.hasSupplier(type)) {
					throw new IllegalStateException("No default attributes were registered for " + spec.name);
				}
			});
		}
		return type;
	}

	private static <T extends Entity> EntityType<T> register(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, Silverfishyr.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	/// Puts [SilverfishyrConfig]'s switch in front of a mob's own spawn rules.
	///
	/// Only the two natural reasons are gated. A spawn egg, `/summon`, a command block or a
	/// spawner all create the mob on purpose, and a switch that quietly breaks them would
	/// make the mob impossible to test without editing the file back.
	private static <T extends Mob> SpawnPlacements.SpawnPredicate<T> gated(
			SpawnPlacements.SpawnPredicate<T> rules) {
		return (type, level, reason, pos, random) ->
				(!natural(reason) || SilverfishyrConfig.isSpawnEnabled(type))
						&& rules.test(type, level, reason, pos, random);
	}

	private static boolean natural(EntitySpawnReason reason) {
		return reason == EntitySpawnReason.NATURAL || reason == EntitySpawnReason.CHUNK_GENERATION;
	}

	/// What a mob needs to exist, in one place.
	///
	/// The defaults are the common case: a ground-walking mob on the motion-blocking
	/// heightmap, tracked within ten chunks, following the vanilla spawn rules. Every
	/// field a mob does not override is one nobody has to copy from its neighbour.
	private static final class MobSpec<T extends Mob> {
		private final EntityType.EntityFactory<T> factory;
		private final String name;
		private final MobCategory category;

		private float width = 1.0f;
		private float height = 1.0f;
		private float eyeHeight;
		private int trackingRange = 10;
		private SpawnPlacementType placement = SpawnPlacementTypes.ON_GROUND;
		private Heightmap.Types heightmap = Heightmap.Types.MOTION_BLOCKING_NO_LEAVES;
		private SpawnPlacements.SpawnPredicate<T> spawnRules =
				(type, level, reason, pos, random) -> Mob.checkMobSpawnRules(type, level, reason, pos, random);
		private Supplier<AttributeSupplier.Builder> attributes;

		private MobSpec(EntityType.EntityFactory<T> factory, String name, MobCategory category) {
			this.factory = factory;
			this.name = name;
			this.category = category;
		}

		private MobSpec<T> sized(float width, float height) {
			this.width = width;
			this.height = height;
			return this;
		}

		private MobSpec<T> eyeHeight(float eyeHeight) {
			this.eyeHeight = eyeHeight;
			return this;
		}

		private MobSpec<T> trackingRange(int trackingRange) {
			this.trackingRange = trackingRange;
			return this;
		}

		private MobSpec<T> spawnRules(SpawnPlacements.SpawnPredicate<T> spawnRules) {
			this.spawnRules = spawnRules;
			return this;
		}

		private MobSpec<T> attributes(Supplier<AttributeSupplier.Builder> attributes) {
			this.attributes = attributes;
			return this;
		}
	}
}
