package com.ibiocat.silverfishyr.effect;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;

/// Purple gas — poison that is allowed to finish the job.
///
/// Vanilla poison stops at half a heart; canon says venom "может убить", so this one
/// keeps ticking on a dying target.
public class VenomEffect extends MobEffect {
	public static final int COLOR = 0x8820E8;

	public VenomEffect() {
		super(MobEffectCategory.HARMFUL, COLOR);
	}

	@Override
	public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
		entity.hurtServer(level, entity.damageSources().magic(), 1.0F);
		return true;
	}

	@Override
	public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
		int interval = Math.max(10, 25 >> amplifier);
		return duration % interval == 0;
	}
}
