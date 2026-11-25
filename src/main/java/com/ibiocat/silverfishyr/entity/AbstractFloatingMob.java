package com.ibiocat.silverfishyr.entity;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.constant.DefaultAnimations;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomFlyingGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/// Shared base for this mod's floating, neutral mobs.
///
/// Both Ionic (Ионик) and Hollyphant (Святослоник) hover, ignore the player until
/// provoked, and share the same four animation clips: `idle`, `walk`, `attack`,
/// `death`. Keeping that in one place means a third floater costs a subclass and a
/// registration line, not another copy of this file.
///
/// 26.x has no `FlyingMob` any more: flight is a [FlyingMoveControl] plus a
/// [FlyingPathNavigation] on top of a regular [PathfinderMob].
///
/// Three things a hovering mob gets wrong for free, and this class answers for all of
/// them: it takes fall damage when it grazes the ground, it climbs forever while
/// wandering, and its death clip is longer than the twenty ticks vanilla keeps a corpse.
public abstract class AbstractFloatingMob extends PathfinderMob implements GeoEntity {
	private static final RawAnimation IDLE_ANIM = RawAnimation.begin().thenLoop("idle");
	private static final RawAnimation WALK_ANIM = RawAnimation.begin().thenLoop("walk");
	/// Shared so a subclass can play the same clip through its own triggerable controller.
	protected static final RawAnimation ATTACK_ANIM = RawAnimation.begin().thenPlay("attack");
	private static final RawAnimation DEATH_ANIM = RawAnimation.begin().thenPlayAndHold("death");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	/// The light block that walks with this mob, for the subclasses that have one.
	private final Radiance radiance = new Radiance();

	protected AbstractFloatingMob(EntityType<? extends PathfinderMob> entityType, Level level) {
		super(entityType, level);
		this.moveControl = new FlyingMoveControl(this, 20, true);
		// Hovering creatures never really land, so gravity would only drag them down.
		this.setNoGravity(true);
	}

	/// How long the corpse stays for the death clip to play out, in ticks.
	///
	/// Vanilla removes a mob after twenty ticks, which is fine for a mob whose death is
	/// also one second. Dima's clips are longer than that — 1.25 s for the Hollyphant and
	/// 2 s for the Ionic — so without this the clip is cut in half and reads as "no death
	/// animation at all".
	protected abstract int deathTicks();

	/// Ceiling, in blocks above the surface underneath. `0` disables the limit.
	///
	/// Both floaters used to climb until the player lost sight of them; the design doc puts
	/// the Hollyphant back down at sixteen blocks and the Ionic at six.
	protected abstract int maxHeightAboveSurface();

	@Override
	public void tick() {
		super.tick();
		if (this.level() instanceof ServerLevel serverLevel) {
			this.radiance.tick(serverLevel, this, this.lightEmission());
			if (!this.isDeadOrDying()) {
				clampAltitude();
			}
		}
	}

	/// Keeps the mob under its own ceiling, measured from the ground right below it.
	///
	/// Done on the server only: the client receives the corrected position, and asking a
	/// client-side chunk for a heightmap is not dependable while chunks stream in.
	private void clampAltitude() {
		int limit = maxHeightAboveSurface();
		if (limit <= 0) {
			return;
		}
		int surfaceY = this.level().getHeight(
				Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				Mth.floor(this.getX()),
				Mth.floor(this.getZ()));
		double ceiling = surfaceY + limit;
		if (this.getY() <= ceiling) {
			return;
		}
		Vec3 movement = this.getDeltaMovement();
		this.setPos(this.getX(), ceiling, this.getZ());
		// The flight control already asked for "up"; leaving it alone would re-climb next tick.
		this.setDeltaMovement(movement.x, Math.min(0.0D, movement.y), movement.z);
	}

	/// A creature that never walks on the ground does not land on it either.
	@Override
	public boolean causeFallDamage(double fallDistance, float multiplier, DamageSource source) {
		return false;
	}

	/// Vanilla's twenty-tick corpse, stretched to whatever the death clip needs.
	@Override
	protected void tickDeath() {
		++this.deathTime;
		if (this.deathTime < deathTicks()) {
			return;
		}
		if (!this.level().isClientSide() && !this.isRemoved()) {
			this.level().broadcastEntityEvent(this, (byte) 60);
			this.remove(Entity.RemovalReason.KILLED);
		}
	}

	/// Light level this mob pours into the world, 0-15. `0` means the mob only *looks* bright.
	///
	/// Strictly separate from the emissive render pass: that one makes the mob visible in the
	/// dark, this one makes the floor visible around it. The block is what the player sees as
	/// a halo, and because it is a real light source it also keeps monsters from spawning next
	/// to a glowing creature.
	protected int lightEmission() {
		return 0;
	}

	@Override
	public void remove(Entity.RemovalReason reason) {
		// Death, despawn and chunk unload all end here: the light must not outlive the mob.
		if (this.level() instanceof ServerLevel serverLevel) {
			this.radiance.clear(serverLevel);
		}
		super.remove(reason);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		this.radiance.save(output);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.radiance.load(input);
	}

	/// Ground navigation cannot path through open air.
	@Override
	protected PathNavigation createNavigation(Level level) {
		FlyingPathNavigation navigation = new FlyingPathNavigation(this, level);
		navigation.setCanFloat(true);
		return navigation;
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new WaterAvoidingRandomFlyingGoal(this, 1.0D));
		this.goalSelector.addGoal(2, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(3, new RandomLookAroundGoal(this));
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
			return state.setAndContinue(IDLE_ANIM);
		}));
		controllers.add(DefaultAnimations.genericAttackAnimation(ATTACK_ANIM));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
