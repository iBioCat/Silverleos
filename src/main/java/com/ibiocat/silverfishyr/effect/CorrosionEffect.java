package com.ibiocat.silverfishyr.effect;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

/// Yellow gas — sulfur. Nausea plus a slow burn.
///
/// Canon: "тошнота плюс периодический урон". Damage is rarer than venom and, like
/// suffocation, cannot land the killing blow: corrosion is the gas that ruins a fight,
/// not the one that ends it.
public class CorrosionEffect extends MobEffect {
	public static final int COLOR = 0xD8C63C;

	public CorrosionEffect() {
		super(MobEffectCategory.HARMFUL, COLOR);
	}

	@Override
	public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
		if (entity.getHealth() > 1.0F) {
			entity.hurtServer(level, entity.damageSources().magic(), 1.0F);
		}
		// Keep the screen swimming while the gas sits on the target. Refreshing instead
		// of stacking means it fades on its own shortly after the cloud expires.
		entity.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 140, 0, false, false, true));
		return true;
	}

	@Override
	public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
		int interval = Math.max(20, 60 >> amplifier);
		return duration % interval == 0;
	}
}
