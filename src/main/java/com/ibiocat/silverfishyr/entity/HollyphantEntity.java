package com.ibiocat.silverfishyr.entity;

import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.object.PlayState;
import com.ibiocat.silverfishyr.effect.UpliftEffect;
import com.ibiocat.silverfishyr.registry.ModEffects;
import com.ibiocat.silverfishyr.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomFlyingGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.EnumSet;

/// Hollyphant (Святослоник) — neutral floating holy elephant.
///
/// Canon: drifts around, ignores the player until provoked, then lifts the player off the
/// ground for five seconds and lets go. There is no melee damage at all — the fall is
/// the attack, which is why the lift is worth dodging rather than tanking. It only casts
/// again once the debuff has run out, so the ride cannot be extended.
///
/// Spawn: daytime on the surface, often in the mountains, also in flower forests and
/// jungles, one per 3x3 chunks. Torches have no say in it, per the design doc.
public class HollyphantEntity extends AbstractFloatingMob {
	/// Canon: "дистанция атаки не более 6 блоков".
	private static final double ATTACK_RANGE = 6.0D;
	/// Walk away far enough and it loses interest instead of trailing forever.
	private static final double LOSE_RANGE = 32.0D;
	/// Half a second of raised trunk before the lift lands.
	private static final int CAST_WINDUP_TICKS = 10;
	/// Canon: "не более одного на площадь 3х3" — the questions sheet settled on chunks.
	private static final int MAX_PER_AREA = 1;
	/// 3x3 chunks is 48 blocks across, so 24 blocks to each side.
	private static final double AREA_RADIUS = 24.0D;
	/// Canon: the drop is "много опыта"; with loot frozen this is the whole reward.
	private static final int XP_REWARD = 20;
	private static final int AMBIENT_PARTICLE_INTERVAL = 10;
	/// Canon calls it a holy beast, and the halo should read as daylight: `15` is the maximum a
	/// light source can give, so the ground around it is lit like a torch would light it.
	private static final int LIGHT_EMISSION = 15;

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

	@Override
	protected int lightEmission() {
		return LIGHT_EMISSION;
	}

	/// `death` is 1.25 s in Dima's animation file, and vanilla keeps a corpse for twenty
	/// ticks — a second. The clip was being cut off just short of the end, which is what
	/// "анимации смерти нет" looked like from the player's side.
	@Override
	protected int deathTicks() {
		return 25;
	}

	/// Dima, 25 Nov: "чтобы он выше 16 блоков не взлетал над уровнем ближайшей поверхности".
	@Override
	protected int maxHeightAboveSurface() {
		return 16;
	}

	/// Natural spawn: daytime on the surface of the mountains, flower forests and jungles.
	/// Eggs and `/summon` skip the checks so it can still be placed anywhere.
	public static boolean checkHollyphantSpawnRules(
			EntityType<HollyphantEntity> type,
			ServerLevelAccessor level,
			EntitySpawnReason reason,
			BlockPos pos,
			RandomSource random) {
		if (reason != EntitySpawnReason.NATURAL && reason != EntitySpawnReason.CHUNK_GENERATION) {
			return Mob.checkMobSpawnRules(type, level, reason, pos, random);
		}
		if (level.getDifficulty() == Difficulty.PEACEFUL) {
			return false;
		}
		// Canon: "спавнится только днем" and "факела никак не влияют на спавн". 4 is the
		// sky-darken threshold vanilla's own isDay() uses.
		if (level.getLevel().getSkyDarken() >= 4) {
			return false;
		}
		// Surface, not a cave: leaves are ignored by this heightmap, so the ground under a
		// jungle canopy still counts as the surface while a cave under a mountain does not.
		if (level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) > pos.getY()) {
			return false;
		}
		// Counting loaded entities is only safe once the chunk is live, not during gen.
		if (reason == EntitySpawnReason.NATURAL && countNearby(level, pos) >= MAX_PER_AREA) {
			return false;
		}
		return Mob.checkMobSpawnRules(type, level, reason, pos, random);
	}

	@Override
	public int getMaxSpawnClusterSize() {
		return MAX_PER_AREA;
	}

	private static int countNearby(ServerLevelAccessor level, BlockPos pos) {
		AABB area = new AABB(pos).inflate(AREA_RADIUS);
		return level.getLevel().getEntitiesOfClass(HollyphantEntity.class, area).size();
	}

	@Override
	protected void registerGoals() {
		// Priorities are spelled out instead of calling super: the lift has to sit above
		// wandering, otherwise an angry Hollyphant drifts off mid-cast.
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new UpliftGoal());
		this.goalSelector.addGoal(2, new WaterAvoidingRandomFlyingGoal(this, 1.0D));
		this.goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(4, new RandomLookAroundGoal(this));
		// Neutral by design: the only way to become a target is to hit it first.
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		super.registerControllers(controllers);
		// A triggered cast instead of the shared swing-driven attack: the clip runs for
		// 2.5 s, and a vanilla swing would cut it off after six ticks.
		controllers.add(new AnimationController<>("uplift", 5, state -> PlayState.STOP)
				.triggerableAnim("cast", ATTACK_ANIM));
	}

	@Override
	public void tick() {
		super.tick();
		if (this.tickCount % AMBIENT_PARTICLE_INTERVAL == 0 && this.level() instanceof ServerLevel serverLevel) {
			// A few gold sparks: the colour that is about to be wrapped around the player.
			// ARGB, not the bare colour: ColourParticleOption carries an alpha channel.
			serverLevel.sendParticles(
					ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, ARGB.opaque(UpliftEffect.COLOR)),
					this.getRandomX(0.8D),
					this.getY(0.9D),
					this.getRandomZ(0.8D),
					1,
					0.0D,
					0.02D,
					0.0D,
					0.0D);
		}
	}

	@Override
	public SoundEvent getAmbientSound() {
		return SoundEvents.ALLAY_AMBIENT_WITHOUT_ITEM;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		// Placeholder trumpet. The allay's chirp is the wrong animal entirely.
		return ModSounds.HOLLYPHANT_CRY;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.ALLAY_DEATH;
	}

	@Override
	public float getVoicePitch() {
		// An elephant borrowing an allay's voice: same samples, an octave lower.
		return 0.7F;
	}

	@Override
	protected int getBaseExperienceReward(ServerLevel level) {
		return XP_REWARD;
	}

	/// Six blocks and a clear line: through a wall it can only hover at the player.
	private boolean canReach(LivingEntity target) {
		return this.distanceToSqr(target) <= ATTACK_RANGE * ATTACK_RANGE && this.hasLineOfSight(target);
	}

	/// Applies the lift. The fall that follows is normal physics, so the damage is too.
	private void castUplift(LivingEntity target) {
		if (!(this.level() instanceof ServerLevel serverLevel)) {
			return;
		}
		if (!target.addEffect(new MobEffectInstance(
				ModEffects.UPLIFT,
				UpliftEffect.DURATION_TICKS,
				0,
				false,
				true,
				true))) {
			return;
		}

		serverLevel.sendParticles(
				new DustParticleOptions(UpliftEffect.COLOR, 1.4F),
				target.getX(),
				target.getY() + target.getBbHeight() * 0.5D,
				target.getZ(),
				18,
				0.55D,
				0.7D,
				0.55D,
				0.02D);
		this.playSound(ModSounds.HOLLYPHANT_CAST, 1.0F, 0.6F);
	}

	/// Follows whoever hit it, then casts whenever the target is inside six blocks and
	/// not already being lifted. There is no melee branch on purpose.
	private class UpliftGoal extends Goal {
		private int castTicks;

		UpliftGoal() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity target = HollyphantEntity.this.getTarget();
			return target != null && target.isAlive();
		}

		@Override
		public boolean canContinueToUse() {
			LivingEntity target = HollyphantEntity.this.getTarget();
			return target != null && target.isAlive()
					&& HollyphantEntity.this.distanceToSqr(target) <= LOSE_RANGE * LOSE_RANGE;
		}

		@Override
		public void stop() {
			HollyphantEntity.this.getNavigation().stop();
			HollyphantEntity.this.setTarget(null);
			this.castTicks = 0;
		}

		@Override
		public void tick() {
			LivingEntity target = HollyphantEntity.this.getTarget();
			if (target == null) {
				return;
			}
			HollyphantEntity.this.getLookControl().setLookAt(target, 30.0F, 30.0F);

			if (this.castTicks > 0) {
				this.castTicks--;
				if (this.castTicks == 0 && HollyphantEntity.this.canReach(target)) {
					HollyphantEntity.this.castUplift(target);
				}
				return;
			}

			// Canon: "дебафф нельзя продлить, пока дебафф на игроке". Keep hovering close,
			// but wait for the ride to end before starting another one.
			if (target.hasEffect(ModEffects.UPLIFT)) {
				if (HollyphantEntity.this.distanceToSqr(target) > ATTACK_RANGE * ATTACK_RANGE) {
					HollyphantEntity.this.getNavigation().moveTo(target, 1.0D);
				}
				return;
			}

			if (!HollyphantEntity.this.canReach(target)) {
				HollyphantEntity.this.getNavigation().moveTo(target, 1.0D);
				return;
			}

			// Pick the player up from the ground, never out of the air: otherwise the next
			// cast lands at the top of the previous one and the fall — the actual attack —
			// never happens.
			if (!target.onGround()) {
				return;
			}

			// The trunk goes up first, and the lift lands when the clip reaches its hit.
			this.castTicks = CAST_WINDUP_TICKS;
			HollyphantEntity.this.getNavigation().stop();
			HollyphantEntity.this.triggerAnim("uplift", "cast");
		}
	}
}
