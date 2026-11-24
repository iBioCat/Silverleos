package com.ibiocat.silverfishyr.entity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;

/// Ionic (Ионик) — neutral floating gas creature.
///
/// Design doc: hovers on its own, ignores the player until hit, then brings a gas
/// cloud that applies suffocation, venom or corrosion depending on its colour.
/// Stage 1 (this class) is the shell: it exists, floats, animates and can be
/// spawned. The gas cloud and the three debuffs are the next step.
public class IonicEntity extends AbstractFloatingMob {
	public IonicEntity(EntityType<? extends IonicEntity> entityType, Level level) {
		super(entityType, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		// Doc: "as fragile as a wither skeleton" (20 HP), reduced damage from projectiles.
		return Mob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, 20.0D)
				.add(Attributes.MOVEMENT_SPEED, 0.25D)
				.add(Attributes.FOLLOW_RANGE, 16.0D)
				.add(Attributes.FLYING_SPEED, 0.4D);
	}
}
