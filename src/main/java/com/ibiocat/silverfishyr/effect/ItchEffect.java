package com.ibiocat.silverfishyr.effect;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;

/// DoT from spit / claws. Vanilla swirling particles use the effect color;
/// damage ticks also play a quiet silverfish step so it reads as mites.
public class ItchEffect extends MobEffect {
	public ItchEffect() {
		super(MobEffectCategory.HARMFUL, 0x9AA07A);
	}

	@Override
	public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
		entity.hurtServer(level, entity.damageSources().magic(), 1.0F);
		entity.playSound(SoundEvents.SILVERFISH_STEP, 0.4F, 1.4F);
		return true;
	}

	@Override
	public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
		int interval = 40 >> amplifier;
		return interval <= 0 || duration % interval == 0;
	}
}
