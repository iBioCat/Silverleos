package com.ibiocat.silverfishyr.entity;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.constant.DefaultAnimations;
import com.geckolib.util.GeckoLibUtil;
import com.ibiocat.silverfishyr.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/// The Silverfishyr (Чешуйник): an ambush cave dweller. Stands still while hidden;
/// walking, a torch, a nearby player, or a hit breaks camouflage. Combat opens
/// with spit, then claws; spit repeats every 10s. Both can apply itch.
///
/// Camouflage is computed on the server and synced as a 0..1 visibility value so
/// every client sees the same blend. The client maps that to an opaque skin made
/// of nearby block textures — not translucency.
public class SilverfishyrEntity extends PathfinderMob implements GeoEntity {
	private static final RawAnimation IDLE_ANIM = RawAnimation.begin().thenLoop("idle");
	private static final RawAnimation WALK_ANIM = RawAnimation.begin().thenLoop("walk");
	private static final RawAnimation HIDE_ANIM = RawAnimation.begin().thenLoop("hide");
	private static final RawAnimation ATTACK_ANIM = RawAnimation.begin().thenPlay("attack");
	private static final RawAnimation DEATH_ANIM = RawAnimation.begin().thenPlayAndHold("death");
	/// Standing up out of the camouflage crouch. The clip is a placeholder generated from
	/// the `hide` → `idle` poses by `tools/make-placeholder-animations.py`; Dima's own
	/// `hands_up` drops in under the same name.
	private static final RawAnimation STAND_ANIM = RawAnimation.begin().thenPlay("hands_up");
	/// The spit used to borrow `attack`; now it has its own name, same placeholder story.
	private static final RawAnimation SHOOTING_ANIM = RawAnimation.begin().thenPlay("shooting");

	private static final EntityDataAccessor<Float> DATA_VISIBILITY =
			SynchedEntityData.defineId(SilverfishyrEntity.class, EntityDataSerializers.FLOAT);

	/// Floor of the synced visibility range. 0 means fully camouflaged.
	private static final float HIDDEN_VISIBILITY = 0.0F;
	private static final float VISIBILITY_STEP = 1.0F / 30.0F;
	private static final float PLAYER_REVEAL_RANGE = 5.0F;
	private static final int BLOCK_LIGHT_REVEAL = 8;
	private static final int REVEAL_AFTER_HIT_TICKS = 40;
	private static final int SPIT_COOLDOWN_TICKS = 10 * 20;
	private static final int SPIT_WINDUP_TICKS = 10;
	/// Canon: "плевок с дистанции не более 10 блоков" — the old 16 outranged the doc.
	private static final float SPIT_MAX_RANGE = 10.0F;
	/// Canon: closer than one block it goes for the claws and does not spit at all.
	private static final float SPIT_MIN_RANGE = 1.0F;
	private static final float SPIT_SPEED = 1.2F;
	private static final float SPIT_INACCURACY = 4.0F;
	/// Canon: "не более одного на 3×3 чанка". 3×3 chunks is 48 blocks across, so 24 to
	/// each side — the same rule the Hollyphant already enforces.
	private static final int MAX_PER_AREA = 1;
	private static final double AREA_RADIUS = 24.0D;
	/// Canon mountain population: above Y 300, well clear of the cave band below.
	private static final int MOUNTAIN_MIN_Y = 300;

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

	/// Previous tick's visibility, used only on the client to lerp with partial ticks.
	private float visibilityO = 1.0F;
	private int forceRevealTicks;
	private int spitCooldown;
	/// Canon: first strike is always a spit, then claws.
	private boolean openedWithSpit;

	public SilverfishyrEntity(EntityType<? extends PathfinderMob> entityType, Level level) {
		super(entityType, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		// Enderman-equivalent on Normal: 40 HP, 7 melee, 0.3 speed. Ranged (skeleton) comes with the spit.
		return Mob.createMobAttributes()
				.add(Attributes.MAX_HEALTH, 40.0D)
				.add(Attributes.MOVEMENT_SPEED, 0.3D)
				.add(Attributes.ATTACK_DAMAGE, 7.0D)
				.add(Attributes.FOLLOW_RANGE, 16.0D)
				.add(Attributes.KNOCKBACK_RESISTANCE, 0.4D);
	}

	/// Natural spawn, two populations, one predicate:
	///
	/// - **mountains** — above [MOUNTAIN_MIN_Y] in a mountain biome, sky visible. Canon says
	///   "горы: высоко, Y > 300", and the light does not matter, which is why the mountain
	///   branch does not look at light at all.
	/// - **caves** — no sky overhead and below the middle of the dimension, light ignored.
	///
	/// Both read the same 3×3-chunk cap. Eggs and `/summon` skip every check so the mob can
	/// still be placed anywhere on purpose.
	public static boolean checkCaveSpawnRules(
			EntityType<SilverfishyrEntity> type,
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
		// Counting loaded entities is only safe once the chunk is live, not during gen.
		if (reason == EntitySpawnReason.NATURAL && countNearby(level, pos) >= MAX_PER_AREA) {
			return false;
		}
		if (level.getBiome(pos).is(BiomeTags.IS_MOUNTAIN) && pos.getY() > MOUNTAIN_MIN_Y) {
			return Mob.checkMobSpawnRules(type, level, reason, pos, random);
		}
		if (level.canSeeSky(pos)) {
			return false;
		}
		int caveMidY = level.getMinY() + level.getHeight() / 2;
		if (pos.getY() > caveMidY) {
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
		return level.getLevel().getEntitiesOfClass(SilverfishyrEntity.class, area).size();
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(DATA_VISIBILITY, 1.0F);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new SpitGoal());
		this.goalSelector.addGoal(2, new RevealedMeleeGoal(1.0D));
		this.goalSelector.addGoal(3, new DisturbedStrollGoal(0.8D));
		this.goalSelector.addGoal(4, new DisturbedLookAtPlayerGoal(8.0F));
		this.goalSelector.addGoal(5, new DisturbedRandomLookGoal());
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new DisturbedNearestPlayerGoal());
	}

	@Override
	public void tick() {
		this.visibilityO = getVisibility();
		super.tick();

		if (!this.level().isClientSide()) {
			if (this.spitCooldown > 0) {
				this.spitCooldown--;
			}
			if (!isDisturbed()) {
				this.getNavigation().stop();
				this.openedWithSpit = false;
			}
			tickCamouflage();
			if (this.hurtTime > 0) {
				unstuckIfEmbedded();
			}
		}
	}

	@Override
	protected void actuallyHurt(ServerLevel level, DamageSource damageSource, float damageAmount) {
		super.actuallyHurt(level, damageSource, damageAmount);
		this.forceRevealTicks = REVEAL_AFTER_HIT_TICKS;
		unstuckIfEmbedded();
	}

	@Override
	public void knockback(double strength, double x, double z) {
		// Hidden next to a wall: full knockback used to push the 1.2-wide box into the block.
		if (getVisibility() < 0.5F) {
			strength *= 0.35D;
		}
		super.knockback(strength, x, z);
	}

	/// Width 1.2 already overlapped adjacent walls; knockback then sank the mob inside.
	/// After a hit, step out of any remaining block overlap.
	private void unstuckIfEmbedded() {
		if (this.level().noCollision(this)) {
			return;
		}
		AABB box = getBoundingBox();
		Vec3 pos = position();
		double[] steps = {0.05D, 0.1D, 0.2D, 0.35D, 0.5D, 0.75D};
		for (double step : steps) {
			for (int dir = 0; dir < 8; dir++) {
				double dx = Mth.cos(dir * Mth.PI / 4.0F) * step;
				double dz = Mth.sin(dir * Mth.PI / 4.0F) * step;
				if (this.level().noCollision(this, box.move(dx, 0.0D, dz))) {
					setPos(pos.x + dx, pos.y, pos.z + dz);
					Vec3 movement = getDeltaMovement();
					setDeltaMovement(0.0D, movement.y, 0.0D);
					return;
				}
			}
		}
	}

	private void tickCamouflage() {
		if (this.forceRevealTicks > 0) {
			this.forceRevealTicks--;
		}

		float target = shouldReveal() ? 1.0F : HIDDEN_VISIBILITY;
		float current = getVisibility();
		float before = current;
		if (current < target) {
			current = Math.min(target, current + VISIBILITY_STEP);
		} else if (current > target) {
			current = Math.max(target, current - VISIBILITY_STEP);
		}

		setVisibility(current);
		// The moment camouflage tips over, not every tick of the ramp: the stand-up clip
		// and its sound fire once per reveal.
		if (before < 0.5F && current >= 0.5F) {
			triggerAnim("reveal", "stand");
			playSound(ModSounds.SILVERFISHYR_REVEAL, 1.0F, 0.9F + this.random.nextFloat() * 0.2F);
		}
	}

	/// External reasons to drop camouflage. Walking is not included: stroll used to
	/// feed back into this and the mob could never settle into a hide.
	private boolean isDisturbed() {
		if (this.getTarget() != null && this.getTarget().isAlive()) {
			return true;
		}
		if (this.forceRevealTicks > 0 || this.hurtTime > 0) {
			return true;
		}
		if (this.level().getBrightness(LightLayer.BLOCK, this.blockPosition()) >= BLOCK_LIGHT_REVEAL) {
			return true;
		}
		Player nearest = this.level().getNearestPlayer(this, PLAYER_REVEAL_RANGE);
		return nearest != null && !nearest.isSpectator();
	}

	private boolean shouldReveal() {
		return isDisturbed() || this.walkAnimation.speed() > 0.02F;
	}

	public float getVisibility() {
		return this.entityData.get(DATA_VISIBILITY);
	}

	private void setVisibility(float visibility) {
		this.entityData.set(DATA_VISIBILITY, Mth.clamp(visibility, HIDDEN_VISIBILITY, 1.0F));
	}

	/// 0 = original skin, 1 = fully replaced by nearby block textures.
	public float getCamouflageAmount() {
		return 1.0F - Mth.clamp(getVisibility(), 0.0F, 1.0F);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putFloat("CamouflageVisibility", getVisibility());
		output.putInt("ForceRevealTicks", this.forceRevealTicks);
		output.putInt("SpitCooldown", this.spitCooldown);
		output.putBoolean("OpenedWithSpit", this.openedWithSpit);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		setVisibility(input.getFloatOr("CamouflageVisibility", 1.0F));
		this.forceRevealTicks = input.getIntOr("ForceRevealTicks", 0);
		this.spitCooldown = input.getIntOr("SpitCooldown", 0);
		this.openedWithSpit = input.getBooleanOr("OpenedWithSpit", false);
		this.visibilityO = getVisibility();
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.SILVERFISH_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource damageSource) {
		return SoundEvents.SILVERFISH_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.SILVERFISH_DEATH;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		this.playSound(SoundEvents.SILVERFISH_STEP, 0.15F, 1.0F);
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<>("movement", 5, state -> {
			if (isDeadOrDying()) {
				return state.setAndContinue(DEATH_ANIM);
			}
			if (state.isMoving()) {
				return state.setAndContinue(WALK_ANIM);
			}
			// Synced visibility: hide pose while camouflaged, idle once revealed.
			if (getVisibility() < 0.5F) {
				return state.setAndContinue(HIDE_ANIM);
			}
			return state.setAndContinue(IDLE_ANIM);
		}));
		controllers.add(DefaultAnimations.genericAttackAnimation(ATTACK_ANIM));
		// One-shot clips driven by a trigger instead of a swing, so `shooting` and
		// `hands_up` are reachable before Dima's versions of them exist.
		controllers.add(new AnimationController<>("spit", 5, state -> PlayState.STOP)
				.triggerableAnim("spit", SHOOTING_ANIM));
		controllers.add(new AnimationController<>("reveal", 5, state -> PlayState.STOP)
				.triggerableAnim("stand", STAND_ANIM));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		boolean hit = super.doHurtTarget(level, target);
		if (hit) {
			// Canon: the claws are "обычные удары без эффекта" — itch belongs to the spit,
			// which applies it in SilverfishyrSpit#onHitEntity. A claw swing only gets a slap.
			playSound(ModSounds.SILVERFISHYR_CLAW, 1.0F, 0.85F + this.random.nextFloat() * 0.3F);
		}
		return hit;
	}

	private void spitAt(LivingEntity target) {
		if (this.level().isClientSide()) {
			return;
		}
		SilverfishyrSpit spit = new SilverfishyrSpit(this.level(), this);
		Vec3 to = target.getEyePosition().subtract(spit.position());
		spit.shoot(to.x, to.y, to.z, SPIT_SPEED, SPIT_INACCURACY);
		this.level().addFreshEntity(spit);
		playSound(ModSounds.SILVERFISHYR_SPIT, 1.0F, 0.75F + this.random.nextFloat() * 0.3F);
		// No swing: the shared swing-driven `attack` clip used to fire here and read as a
		// melee lunge. The spit now has its own triggerable clip instead.
		triggerAnim("spit", "spit");
		this.openedWithSpit = true;
		this.spitCooldown = SPIT_COOLDOWN_TICKS;
	}

	private final class SpitGoal extends Goal {
		private int windup;

		private SpitGoal() {
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity target = getTarget();
			return target != null
					&& target.isAlive()
					&& spitCooldown <= 0
					&& distanceTo(target) > SPIT_MIN_RANGE
					&& distanceTo(target) < SPIT_MAX_RANGE
					&& hasLineOfSight(target);
		}

		@Override
		public void start() {
			windup = SPIT_WINDUP_TICKS;
			getNavigation().stop();
		}

		@Override
		public boolean canContinueToUse() {
			return windup > 0 && canUse();
		}

		@Override
		public void tick() {
			LivingEntity target = getTarget();
			if (target == null) {
				return;
			}
			getLookControl().setLookAt(target, 30.0F, 30.0F);
			if (--windup <= 0) {
				spitAt(target);
			}
		}
	}

	private final class RevealedMeleeGoal extends MeleeAttackGoal {
		private RevealedMeleeGoal(double speedModifier) {
			super(SilverfishyrEntity.this, speedModifier, true);
		}

		@Override
		public boolean canUse() {
			return openedWithSpit && super.canUse();
		}
	}

	private final class DisturbedNearestPlayerGoal extends NearestAttackableTargetGoal<Player> {
		private DisturbedNearestPlayerGoal() {
			super(SilverfishyrEntity.this, Player.class, true);
		}

		@Override
		public boolean canUse() {
			return isDisturbed() && super.canUse();
		}
	}

	private final class DisturbedStrollGoal extends WaterAvoidingRandomStrollGoal {
		private DisturbedStrollGoal(double speedModifier) {
			super(SilverfishyrEntity.this, speedModifier);
		}

		@Override
		public boolean canUse() {
			return isDisturbed() && super.canUse();
		}

		@Override
		public boolean canContinueToUse() {
			return isDisturbed() && super.canContinueToUse();
		}
	}

	private final class DisturbedLookAtPlayerGoal extends LookAtPlayerGoal {
		private DisturbedLookAtPlayerGoal(float lookDistance) {
			super(SilverfishyrEntity.this, Player.class, lookDistance);
		}

		@Override
		public boolean canUse() {
			return isDisturbed() && super.canUse();
		}

		@Override
		public boolean canContinueToUse() {
			return isDisturbed() && super.canContinueToUse();
		}
	}

	private final class DisturbedRandomLookGoal extends RandomLookAroundGoal {
		private DisturbedRandomLookGoal() {
			super(SilverfishyrEntity.this);
		}

		@Override
		public boolean canUse() {
			return isDisturbed() && super.canUse();
		}

		@Override
		public boolean canContinueToUse() {
			return isDisturbed() && super.canContinueToUse();
		}
	}
}
