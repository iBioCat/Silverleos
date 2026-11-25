package com.ibiocat.silverfishyr.effect;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;

/// Turquoise gas — the drowning tick, halved.
///
/// Canon: "схоже с нехваткой воздуха в воде, но слабее". Drowning is 2 HP per second,
/// so this is 1 HP every two seconds, and it stops at half a heart: the gas wears the
/// player down and slows them, but the kill always belongs to something else.
public class SuffocationEffect extends MobEffect {
	public static final int COLOR = 0x20E7BE;

	public SuffocationEffect() {
		super(MobEffectCategory.HARMFUL, COLOR);
	}

	@Override
	public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
		if (entity.getHealth() > 1.0F) {
			entity.hurtServer(level, entity.damageSources().magic(), 1.0F);
		}
		return true;
	}

	@Override
	public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
		int interval = Math.max(10, 40 >> amplifier);
		return duration % interval == 0;
	}
}
