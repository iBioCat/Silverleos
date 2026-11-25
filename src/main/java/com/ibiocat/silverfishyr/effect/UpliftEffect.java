package com.ibiocat.silverfishyr.effect;

import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ARGB;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

/// Golden lift — the Hollyphant's only attack.
///
/// Canon: "five seconds of being pulled up, then dropped". The lift itself is vanilla
/// levitation, worn invisibly: the client knows the effect and runs the exact same
/// physics, so the rise is smooth instead of a stream of server-side position
/// corrections. Five seconds of levitation I is about five blocks up — the "+6" from the
/// design questions, near enough — and when both effects expire the player falls with
/// normal gravity doing the damage.
///
/// The debuff is deliberately not refreshable: adding a second instance would merge into
/// the first and extend the ride, so the Hollyphant checks [LivingEntity#hasEffect]
/// before casting (see `HollyphantEntity.UpliftGoal`).
public class UpliftEffect extends MobEffect {
	public static final int COLOR = 0xF2C13C;
	/// Eight seconds, Dima's number of 25 Nov — the doc said five, and five seconds of
	/// levitation barely gets a player over the treetops. The effect still ends on its own
	/// and cannot be refreshed: [LivingEntity#hasEffect] is checked before every cast.
	public static final int DURATION_TICKS = 8 * 20;
	private static final int PARTICLE_INTERVAL = 4;

	public UpliftEffect() {
		super(MobEffectCategory.HARMFUL, COLOR);
	}

	@Override
	public void onEffectAdded(LivingEntity entity, int amplifier) {
		// Invisible on purpose: no particles of its own, no HUD icon. The player sees the
		// gold Uplift icon and the gold swirls below, never the machinery.
		entity.addEffect(new MobEffectInstance(
				MobEffects.LEVITATION,
				DURATION_TICKS,
				0,
				false,
				false,
				false));
	}

	@Override
	public boolean applyEffectTick(ServerLevel level, LivingEntity entity, int amplifier) {
		// The doc asks for "золотые загогулины" around the lifted player; the effect's own
		// particles are one pixel each, so the cloud is drawn explicitly.
		// ARGB, not the bare colour: ColourParticleOption carries an alpha channel.
		level.sendParticles(
				ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, ARGB.opaque(COLOR)),
				entity.getX(),
				entity.getY() + entity.getBbHeight() * 0.5D,
				entity.getZ(),
				3,
				0.35D,
				0.45D,
				0.35D,
				0.0D);
		return true;
	}

	/// The base class wants an explicit tick, otherwise [applyEffectTick] never runs.
	@Override
	public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
		return duration % PARTICLE_INTERVAL == 0;
	}
}
