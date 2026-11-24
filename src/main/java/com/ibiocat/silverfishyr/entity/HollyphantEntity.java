package com.ibiocat.silverfishyr.entity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;

/// Hollyphant (Святослоник) — neutral floating holy elephant.
///
/// Design doc: drifts around, ignores the player until provoked, then lifts the
/// player six blocks up for five seconds and drops them. Stage 1 (this class) is
/// the shell: it exists, floats, animates and can be spawned. The lift debuff is
/// the next step.
public class HollyphantEntity extends AbstractFloatingMob {
	public HollyphantEntity(EntityType<? extends HollyphantEntity> entityType, Level level) {
		super(entityType, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		// Doc: zombie-tier health (20 HP), speed close to a phantom.
		return Mob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, 20.0D)
				.add(Attributes.MOVEMENT_SPEED, 0.45D)
				.add(Attributes.FOLLOW_RANGE, 16.0D)
				.add(Attributes.FLYING_SPEED, 0.5D);
	}
}
