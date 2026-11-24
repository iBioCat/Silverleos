package com.ibiocat.silverfishyr.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.Optional;

/// Real light under a glowing mob: an invisible `minecraft:light` block that travels with it.
///
/// The emissive render layer only paints the mob itself — it ignores world lighting, so the
/// creature reads as a lamp while the floor under it stays black. Vanilla 26.1 has no entity
/// light, so the only way to actually light the world is a block, and `minecraft:light` is the
/// one made for it: no shape, no render, no block entity, light level as a block state.
///
/// One block per mob, moved only when the mob crosses into another block, so a hovering Ionic
/// costs a couple of block updates a second instead of one per tick. The position is written to
/// the save together with the mob: on load it is adopted instead of forgotten, otherwise a mob
/// that was saved mid-flight would leave its light behind and the next one would add a second.
///
/// The teleport case is deliberately not covered — these two mobs never leave their level, and
/// a dimension hop would have to restore the block in the level that is being left.
final class Radiance {
	private static final String POS_KEY = "RadiancePos";
	private static final String LEVEL_KEY = "RadianceLevel";
	/// What a level means when the block was not placed by this instance of the mob (an old
	/// save, a level constant tweaked between versions): no level to compare against.
	private static final int UNKNOWN_LEVEL = -1;

	private BlockPos pos;
	private int level = UNKNOWN_LEVEL;

	/// Moves the light with the mob, or puts it out when [light] is zero.
	void tick(ServerLevel world, Entity owner, int light) {
		if (light <= 0) {
			this.clear(world);
			return;
		}
		// Chest height, not the feet: the light block is what the mob *is*, and a block at the
		// feet of a flyer often ends up inside the ground it floats over.
		BlockPos target = BlockPos.containing(
				owner.getX(),
				owner.getY() + owner.getBbHeight() * 0.5D,
				owner.getZ());
		if (target.equals(this.pos) && light == this.level) {
			return;
		}
		this.clear(world);
		// Only open air: replacing terrain would mean remembering what was there and putting it
		// back, and a mob that is clipped into a wall is better off dark for a moment.
		if (!world.getBlockState(target).isAir()) {
			return;
		}
		BlockState state = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, light);
		if (world.setBlockAndUpdate(target, state)) {
			this.pos = target;
			this.level = light;
		}
	}

	/// Puts the light out, but only if that block is still ours: a player may have built there,
	/// and a light block of another level is theirs, not ours.
	void clear(ServerLevel world) {
		if (this.pos == null) {
			return;
		}
		BlockState state = world.getBlockState(this.pos);
		boolean ours = state.getBlock() == Blocks.LIGHT
				&& (this.level == UNKNOWN_LEVEL || state.getValue(LightBlock.LEVEL) == this.level);
		if (ours) {
			world.setBlockAndUpdate(this.pos, Blocks.AIR.defaultBlockState());
		}
		this.pos = null;
		this.level = UNKNOWN_LEVEL;
	}

	void save(ValueOutput output) {
		if (this.pos != null) {
			output.putIntArray(POS_KEY, new int[] {this.pos.getX(), this.pos.getY(), this.pos.getZ()});
			output.putInt(LEVEL_KEY, this.level);
		}
	}

	/// Adopts the position from the save. The block is not touched here: during entity load the
	/// chunk it sits in may not be loaded yet, and the first tick will either find it still ours
	/// or move it.
	void load(ValueInput input) {
		Optional<int[]> saved = input.getIntArray(POS_KEY);
		if (saved.isEmpty()) {
			return;
		}
		int[] xyz = saved.get();
		if (xyz.length == 3) {
			this.pos = new BlockPos(xyz[0], xyz[1], xyz[2]);
			this.level = input.getIntOr(LEVEL_KEY, UNKNOWN_LEVEL);
		}
	}
}
