package com.ibiocat.silverfishyr.entity;

import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.object.PlayState;
import com.ibiocat.silverfishyr.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.AreaEffectCloud;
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
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/// Ionic (Ионик) — a floating gas creature, neutral until provoked.
///
/// Canon: hovers on its own and ignores the player; hit it and it follows and lets out a
/// cloud that reaches 15 blocks and applies the debuff of its own gas — suffocation,
/// venom or corrosion. No melee at all, so the cloud *is* the attack: stay out of range
/// or break line of sight and it can only hover at you.
///
/// The colour is the warning. Variant lives in synched data and in the save, so it is the
/// same creature on every client and after a reload; the renderer picks the texture from
/// it (see `IonicVariant`).
public class IonicEntity extends AbstractFloatingMob {
	private static final EntityDataAccessor<Integer> DATA_VARIANT =
			SynchedEntityData.defineId(IonicEntity.class, EntityDataSerializers.INT);

	/// Canon: "дальность облака — 15 блоков".
	private static final double CLOUD_RANGE = 15.0D;
	/// Radius of the real [AreaEffectCloud] the cast leaves behind: whoever is inside it
	/// breathes the gas, whoever walked around it does not. Dima, 25 Nov: "и только если
	/// попадаешь в это облако, то получаешь урон".
	private static final float CLOUD_RADIUS = 2.5F;
	private static final int CLOUD_DURATION_TICKS = 100;
	/// How long the cloud itself hangs in the air before it melts away.
	private static final int CLOUD_LIFETIME_TICKS = 100;
	/// The cast is the whole `attack` clip — two seconds. Dima: "он как бы его кастует,
	/// поэтому анимация продолжительная"; the cloud leaves on the clip's release frame.
	private static final int CAST_WINDUP_TICKS = 40;
	/// Ticks the cloud spends travelling from the Ionic to the player.
	private static final int CLOUD_FLIGHT_TICKS = 12;
	/// Breathing room between clouds, so a single Ionic cannot chain-lock a fight.
	private static final int CLOUD_COOLDOWN_TICKS = 60;
	/// Canon: "не более одного-двух на площадь 2х2 чанка".
	private static final int MAX_PER_AREA = 2;
	private static final double AREA_RADIUS = 16.0D;
	/// Canon: "факела не дают Ионику спавниться".
	private static final int TORCH_LIGHT = 8;
	private static final int AMBIENT_PARTICLE_INTERVAL = 4;
	/// One swirl reads as a spark; a dozen hanging around the body read as gas.
	private static final int AMBIENT_PARTICLE_COUNT = 2;
	/// The gas is faintly luminous, so the air around it is lit even when nothing else is:
	/// `12` is a strong glow that still gets eaten by a cave's darkness a dozen blocks out.
	private static final int LIGHT_EMISSION = 12;
	private static final float PROJECTILE_DAMAGE_MULTIPLIER = 0.5F;

	private int cloudCooldown;
	/// The cloud that is currently in the air, and the last leg of its flight.
	///
	/// A vanilla [AreaEffectCloud] does all the work — particles, radius, "who is inside" —
	/// so nothing new had to be registered or rendered. It just has no idea how to travel,
	/// and Dima's attack moves: he pulls his arms back and pushes the cloud at the player.
	private AreaEffectCloud flyingCloud;
	private int cloudFlightTicks;
	private Vec3 cloudTarget;

	public IonicEntity(EntityType<? extends IonicEntity> entityType, Level level) {
		super(entityType, level);
		this.setVariant(IonicVariant.values()[this.random.nextInt(IonicVariant.values().length)]);
	}

	public static AttributeSupplier.Builder createAttributes() {
		// Doc: "as fragile as a wither skeleton" (20 HP), reduced damage from projectiles.
		return Mob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, 20.0D)
				.add(Attributes.MOVEMENT_SPEED, 0.25D)
				.add(Attributes.FOLLOW_RANGE, 16.0D)
				.add(Attributes.FLYING_SPEED, 0.4D);
	}

	@Override
	protected int lightEmission() {
		return LIGHT_EMISSION;
	}

	/// `death` is two seconds and vanilla clears the corpse after one, so the clip was
	/// being cut in half — Dima's "анимация смерти работает некорректно".
	@Override
	protected int deathTicks() {
		return 40;
	}

	/// Dima, 25 Nov: "чтобы он выше 6 блоков не взлетал над уровнем ближайшей поверхности".
	@Override
	protected int maxHeightAboveSurface() {
		return 6;
	}

	/// Natural spawn: caves, mountains and forests, but torches and crowds keep it away.
	/// Eggs and `/summon` skip the checks so it can still be placed anywhere for testing.
	public static boolean checkIonicSpawnRules(
			EntityType<IonicEntity> type,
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
		// A torch within reach is enough to make the air stop being gas.
		if (level.getBrightness(LightLayer.BLOCK, pos) >= TORCH_LIGHT) {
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
		return level.getLevel().getEntitiesOfClass(IonicEntity.class, area).size();
	}

	@Override
	protected void registerGoals() {
		// Priorities are spelled out instead of calling super, because the gas cloud has to
		// sit above wandering: an angry Ionic follows, it does not drift off mid-fight.
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new GasCloudGoal());
		this.goalSelector.addGoal(2, new WaterAvoidingRandomFlyingGoal(this, 1.0D));
		this.goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(4, new RandomLookAroundGoal(this));
		// Neutral by design: the only way to become a target is to hit it first.
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_VARIANT, IonicVariant.SUFFOCATION.ordinal());
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("Variant", this.getVariant().ordinal());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.setVariant(IonicVariant.byId(input.getIntOr("Variant", 0)));
	}

	public IonicVariant getVariant() {
		return IonicVariant.byId(this.entityData.get(DATA_VARIANT));
	}

	private void setVariant(IonicVariant variant) {
		this.entityData.set(DATA_VARIANT, variant.ordinal());
	}

	/// Arrows and other projectiles mostly pass through gas. Canon: reduced damage from
	/// ranged attacks, so the bow is a bad answer and the sword is the right one.
	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.is(DamageTypeTags.IS_PROJECTILE)) {
			amount *= PROJECTILE_DAMAGE_MULTIPLIER;
		}
		return super.hurtServer(level, source, amount);
	}

	@Override
	public SoundEvent getAmbientSound() {
		return SoundEvents.BREEZE_IDLE_AIR;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		// Placeholder screech: the breeze's own hurt sound reads as wind, not as a cry.
		return ModSounds.IONIC_SCREAM;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.BREEZE_DEATH;
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel serverLevel)) {
			return;
		}
		if (this.tickCount % AMBIENT_PARTICLE_INTERVAL == 0) {
			this.emitAmbientGas(serverLevel);
		}
		this.tickCloud();
	}

	/// Moves the cast cloud along its flight path, and lets go of it when it lands.
	///
	/// A straight interpolation is enough and is what the player sees: a puff that leaves
	/// the Ionic's hands and drifts to where they stood. It is not homing — the target
	/// position is remembered at launch, so walking out of the way works.
	private void tickCloud() {
		AreaEffectCloud cloud = this.flyingCloud;
		if (cloud == null) {
			return;
		}
		if (!cloud.isAlive()) {
			this.flyingCloud = null;
			return;
		}
		if (this.cloudFlightTicks <= 0 || this.cloudTarget == null) {
			return;
		}
		this.cloudFlightTicks--;
		Vec3 here = cloud.position();
		Vec3 delta = this.cloudTarget.subtract(here);
		double step = 1.0D / (this.cloudFlightTicks + 1);
		cloud.setPos(here.x + delta.x * step, here.y + delta.y * step, here.z + delta.z * step);
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		super.registerControllers(controllers);
		// The cast had no clip at all: an Ionic never sets `swinging`, so the shared
		// swing-driven attack animation could not fire even in principle.
		controllers.add(new AnimationController<>("cast", 5, state -> PlayState.STOP)
				.triggerableAnim("cast", ATTACK_ANIM));
	}

	/// Debuff swirls, the same ones a potion paints around its victim: they betray the gas
	/// colour before the cloud does, and they read as "poisoned air".
	///
	/// The colour goes in as ARGB — [ColorParticleOption] reads the alpha channel, while
	/// [IonicVariant#color] is a bare `0xRRGGBB`. Without [ARGB#opaque] every swirl was
	/// fully transparent, which is exactly why the gas used to be invisible.
	private void emitAmbientGas(ServerLevel serverLevel) {
		serverLevel.sendParticles(
				ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, ARGB.opaque(this.getVariant().color())),
				this.getX(),
				this.getY(0.8D),
				this.getZ(),
				AMBIENT_PARTICLE_COUNT,
				0.45D,
				0.35D,
				0.45D,
				0.0D);
	}

	/// Lets the cloud out: a real [AreaEffectCloud] at the Ionic's hands, aimed at where the
	/// player stood when the cast finished.
	///
	/// Everything the cloud needs is vanilla — radius, particles, "apply the effect to what
	/// is inside". The only thing it cannot do is travel, so [tickCloud] carries it.
	private void castCloud(LivingEntity target) {
		if (!(this.level() instanceof ServerLevel serverLevel)) {
			return;
		}
		IonicVariant gas = this.getVariant();
		AreaEffectCloud cloud = new AreaEffectCloud(serverLevel, this.getX(), this.getEyeY() - 0.5D, this.getZ());
		cloud.setOwner(this);
		cloud.setRadius(CLOUD_RADIUS);
		cloud.setDuration(CLOUD_LIFETIME_TICKS);
		cloud.setWaitTime(0);
		// Shrinks away as it expires instead of vanishing between two frames.
		cloud.setRadiusPerTick(-CLOUD_RADIUS / CLOUD_LIFETIME_TICKS);
		cloud.setCustomParticle(
				ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, ARGB.opaque(gas.color())));
		cloud.addEffect(new MobEffectInstance(gas.effect(), CLOUD_DURATION_TICKS, 0, false, true, true));
		serverLevel.addFreshEntity(cloud);

		this.flyingCloud = cloud;
		this.cloudTarget = target.position().add(0.0D, target.getBbHeight() * 0.5D, 0.0D);
		this.cloudFlightTicks = CLOUD_FLIGHT_TICKS;
		this.playSound(ModSounds.IONIC_GAS, 1.2F, 0.6F);
	}

	/// Follows whoever hit it and casts whenever the target is inside its reach.
	///
	/// The attack is now two-phase, matching the clip: the arms pull back for
	/// [CAST_WINDUP_TICKS] and only then does the cloud leave, so being hit has a moment
	/// you can see and step out of.
	private class GasCloudGoal extends Goal {
		/// Ticks left of the cast that is currently being performed; `0` means "not casting".
		private int casting;

		GasCloudGoal() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity target = IonicEntity.this.getTarget();
			return target != null && target.isAlive();
		}

		@Override
		public boolean canContinueToUse() {
			LivingEntity target = IonicEntity.this.getTarget();
			// Walk away far enough and the Ionic loses interest instead of trailing forever.
			return target != null && target.isAlive()
					&& IonicEntity.this.distanceToSqr(target) <= 32.0D * 32.0D;
		}

		@Override
		public void start() {
			this.casting = 0;
		}

		@Override
		public void stop() {
			IonicEntity.this.getNavigation().stop();
			IonicEntity.this.setTarget(null);
			this.casting = 0;
		}

		@Override
		public void tick() {
			LivingEntity target = IonicEntity.this.getTarget();
			if (target == null) {
				return;
			}
			IonicEntity.this.getLookControl().setLookAt(target, 30.0F, 30.0F);

			// While casting it stands where it is: a caster that keeps walking reads as a
			// bug, and the arms are doing the work anyway.
			if (this.casting > 0) {
				if (--this.casting == 0 && IonicEntity.this.distanceTo(target) <= CLOUD_RANGE) {
					IonicEntity.this.castCloud(target);
					IonicEntity.this.cloudCooldown = CLOUD_COOLDOWN_TICKS;
				}
				return;
			}

			IonicEntity.this.getNavigation().moveTo(target, 1.0D);

			if (IonicEntity.this.cloudCooldown > 0) {
				IonicEntity.this.cloudCooldown--;
				return;
			}
			// Casting needs open air — gas does not seep through walls.
			if (IonicEntity.this.distanceTo(target) <= CLOUD_RANGE && IonicEntity.this.hasLineOfSight(target)) {
				this.casting = CAST_WINDUP_TICKS;
				IonicEntity.this.getNavigation().stop();
				IonicEntity.this.triggerAnim("cast", "cast");
			}
		}
	}
}
