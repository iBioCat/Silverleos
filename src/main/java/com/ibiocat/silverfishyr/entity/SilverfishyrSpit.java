package com.ibiocat.silverfishyr.entity;

import com.ibiocat.silverfishyr.registry.ModEffects;
import com.ibiocat.silverfishyr.registry.ModEntities;
import com.ibiocat.silverfishyr.registry.ModItems;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;

/// Goo spit. Sprite is the silverfishyr_spit item, not a slime ball.
public class SilverfishyrSpit extends ThrowableItemProjectile {
	public static final float DAMAGE = 3.0F;
	public static final int ITCH_TICKS = 8 * 20;

	public SilverfishyrSpit(EntityType<? extends SilverfishyrSpit> type, Level level) {
		super(type, level);
	}

	public SilverfishyrSpit(Level level, LivingEntity owner) {
		super(ModEntities.SILVERFISHYR_SPIT, owner, level, new ItemStack(ModItems.SILVERFISHYR_SPIT));
	}

	@Override
	protected Item getDefaultItem() {
		return ModItems.SILVERFISHYR_SPIT;
	}

	@Override
	protected void onHitEntity(EntityHitResult result) {
		super.onHitEntity(result);
		Entity target = result.getEntity();
		if (target.level() instanceof ServerLevel server && target instanceof LivingEntity living) {
			Entity owner = getOwner();
			LivingEntity attacker = owner instanceof LivingEntity livingOwner ? livingOwner : null;
			living.hurtServer(server, damageSources().mobProjectile(this, attacker), DAMAGE);
			living.addEffect(new MobEffectInstance(ModEffects.ITCH, ITCH_TICKS, 0, false, false, true));
		}
		discard();
	}
}
