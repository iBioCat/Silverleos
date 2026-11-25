package com.ibiocat.silverfishyr.client.render;

import com.geckolib.constant.dataticket.DataTicket;
import com.google.common.reflect.TypeToken;
import com.ibiocat.silverfishyr.Silverfishyr;
import com.ibiocat.silverfishyr.entity.SilverfishyrEntity;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/// Builds an opaque per-entity skin from the block faces around the mob.
///
/// Transparent UV holes stay empty; every opaque texel is painted with a block
/// face and blended back toward the original skin as the mob reveals.
///
/// Two palettes, not one: whatever the mob stands on paints the legs and everything
/// else paints the body, in the proportions the canon asks for. The texels that belong
/// to a leg are not guessable from the texture — see {@link CamoRegions}.
///
/// Faces are taken the way a player would actually see them: the top of the
/// floor, the side of a wall, the underside of a ceiling. That matters more than
/// it sounds — a grass block's particle sprite is dirt, so sampling it turned the
/// mob brown on any lawn. Each face also keeps its own block tint, which is what
/// makes grass follow the biome (plains green, savanna straw, jungle lime) even
/// though the block underfoot never changes.
final class CamouflageTextures {
	static final DataTicket<Identifier> TEXTURE_TICKET =
			DataTicket.create("silverfishyr_camo_texture", new TypeToken<Identifier>() {});

	static final Identifier ORIGINAL_TEXTURE = Silverfishyr.id("textures/entity/silverfishyr.png");

	private static final int SIZE = 64;
	/// How far around the mob blocks are read, in blocks.
	private static final int RADIUS = 2;
	/// Highest block above the feet that still counts as surroundings.
	private static final int CEILING = 2;
	/// Floor, feet, head, ceiling: the floor wins because it is what you see behind him.
	private static final double[] LEVEL_WEIGHTS = {6.0, 3.0, 2.0, 1.0};
	/// Nearby-block check while standing still. 5-tick rebuilds made the scales rustle.
	private static final int SURROUNDINGS_CHECK_INTERVAL = 20;

	private static final List<Spot> SPOTS = buildSpots();
	private static final Map<Integer, Entry> ENTRIES = new ConcurrentHashMap<>();
	private static final Map<Identifier, NativeImage> BLOCK_IMAGES = new ConcurrentHashMap<>();
	private static @Nullable int[] originalPixels;

	private CamouflageTextures() {}

	static Identifier textureFor(SilverfishyrEntity entity) {
		float camo = entity.getCamouflageAmount();
		if (camo < 0.02F || entity.isRemoved()) {
			release(entity.getId());
			return ORIGINAL_TEXTURE;
		}

		Entry entry = ENTRIES.computeIfAbsent(entity.getId(), CamouflageTextures::createEntry);
		BlockPos floor = entity.blockPosition().below();
		boolean moving = Math.abs(entry.lastCamo - camo) > 0.02F;
		boolean relocated = !floor.equals(entry.lastFloor);
		boolean surroundingsChanged = false;
		if (!moving && !relocated && entity.tickCount % SURROUNDINGS_CHECK_INTERVAL == 0) {
			surroundingsChanged = signature(entity) != entry.lastSignature;
		}
		if (!moving && !relocated && !surroundingsChanged) {
			return entry.id;
		}

		rebuild(entity, entry, camo, floor);
		return entry.id;
	}

	private static Entry createEntry(int entityId) {
		Identifier id = Silverfishyr.id("dynamic/camo/" + entityId);
		DynamicTexture texture = new DynamicTexture(() -> "silverfishyr camo " + entityId, SIZE, SIZE, true);
		Minecraft.getInstance().getTextureManager().register(id, texture);
		return new Entry(id, texture);
	}

	private static void rebuild(SilverfishyrEntity entity, Entry entry, float camo, BlockPos floor) {
		NativeImage dest = entry.texture.getPixels();
		int[] source = original();
		if (dest == null || source == null) {
			return;
		}

		Surroundings surroundings = collect(entity);
		int[] painted = CamoPainter.paint(
				source, SIZE, SIZE, surroundings.base(), surroundings.floor(),
				CamoRegions.legs(), camo);
		for (int y = 0; y < SIZE; y++) {
			for (int x = 0; x < SIZE; x++) {
				dest.setPixel(x, y, painted[y * SIZE + x]);
			}
		}

		entry.texture.upload();
		entry.lastCamo = camo;
		entry.lastFloor = floor;
		entry.lastSignature = signature(entity);
	}

	/// Block states alone are not enough: the grass tint changes the moment the
	/// mob crosses a biome border, without a single block changing underfoot.
	private static int signature(SilverfishyrEntity entity) {
		Level level = entity.level();
		BlockPos origin = entity.blockPosition();
		int hash = 1;
		for (Spot spot : SPOTS) {
			BlockPos pos = origin.offset(spot.dx(), spot.dy(), spot.dz());
			BlockState state = level.getBlockState(pos);
			hash = 31 * hash + state.hashCode();
			if (spot.dy() < 0 && !state.isAir()) {
				hash = 31 * hash + tintFor(level, state, pos, 0);
			}
		}
		return hash;
	}

	private static Surroundings collect(SilverfishyrEntity entity) {
		Minecraft minecraft = Minecraft.getInstance();
		BlockStateModelSet models = minecraft.getModelManager().getBlockStateModelSet();
		Level level = entity.level();
		BlockPos origin = entity.blockPosition();

		// Split by where the block sits, not by which way its face points: everything at
		// or above the feet is scenery behind the mob, and only the ground it stands on
		// should colour the feet.
		List<CamoPainter.Face> floor = new ArrayList<>();
		List<CamoPainter.Face> walls = new ArrayList<>();
		for (Spot spot : SPOTS) {
			BlockPos pos = origin.offset(spot.dx(), spot.dy(), spot.dz());
			BlockState state = level.getBlockState(pos);
			if (state.isAir() || !state.getFluidState().isEmpty()) {
				continue;
			}

			int[] pixels = composeFace(models, level, state, pos, faceOf(spot));
			if (pixels != null) {
				CamoPainter.Face face = new CamoPainter.Face(pixels, spot.weight());
				(spot.dy() < 0 ? floor : walls).add(face);
			}
		}
		return new Surroundings(floor, walls);
	}

	/// What the mob is standing on, and what stands around it.
	///
	/// The two are kept apart because they are different colours: a cave floor and the wall
	/// beside it should not average into one dusty brown, and the canon asks for the floor
	/// on the legs and the walls on the body.
	private record Surroundings(List<CamoPainter.Face> floor, List<CamoPainter.Face> walls) {
		/// A mob in a one-block hole has a ceiling and a floor but no wall faces at all;
		/// then the floor is the only thing there is to paint the body with.
		private List<CamoPainter.Face> base() {
			return this.walls.isEmpty() ? this.floor : this.walls;
		}
	}

	/// Bakes one visible block face into a FACE x FACE tile.
	///
	/// A face can be several quads — a grass block side is dirt with a tinted
	/// overlay on top of it — so they are composited in model order, each with
	/// its own tint index. Blocks with no quads in that direction (grass, flowers,
	/// torches: their geometry is unculled) fall back to the particle sprite,
	/// which for those models *is* the plant texture.
	private static @Nullable int[] composeFace(
			BlockStateModelSet models, Level level, BlockState state, BlockPos pos, Direction face) {
		try {
			return composeFaceUnchecked(models, level, state, pos, face);
		} catch (RuntimeException exception) {
			// A modded block with a model we do not understand must not take the
			// whole frame down: that face simply does not join the collage.
			Silverfishyr.LOGGER.debug("Camouflage could not bake {}", state, exception);
			return null;
		}
	}

	private static @Nullable int[] composeFaceUnchecked(
			BlockStateModelSet models, Level level, BlockState state, BlockPos pos, Direction face) {
		int[] pixels = new int[CamoPainter.FACE * CamoPainter.FACE];
		BlockStateModel model = models.get(state);

		List<BlockStateModelPart> parts = new ArrayList<>();
		model.collectParts(RandomSource.create(pos.asLong()), parts);

		List<BakedQuad> quads = new ArrayList<>();
		for (BlockStateModelPart part : parts) {
			List<BakedQuad> facing = part.getQuads(face);
			if (facing != null) {
				quads.addAll(facing);
			}
		}
		// Slabs, carpets and other half blocks put their top sheet in the unculled
		// list, so a plain UP lookup finds nothing and the particle sprite would be
		// a downgrade. Only reach for those when the face itself is empty.
		if (quads.isEmpty()) {
			for (BlockStateModelPart part : parts) {
				List<BakedQuad> unculled = part.getQuads(null);
				if (unculled != null) {
					quads.addAll(unculled);
				}
			}
		}

		boolean drew = false;
		for (BakedQuad quad : quads) {
			drew |= drawQuad(pixels, quad, level, state, pos);
		}

		if (!drew) {
			drew = drawSprite(pixels, model.particleMaterial().sprite(), particleTint(level, state, pos));
		}
		return drew ? pixels : null;
	}

	private static boolean drawQuad(int[] pixels, BakedQuad quad, Level level, BlockState state, BlockPos pos) {
		BakedQuad.MaterialInfo material = quad.materialInfo();
		int tint = material.tintIndex() < 0
				? 0xFFFFFF
				: tintFor(level, state, pos, material.tintIndex());
		return drawSprite(pixels, material.sprite(), tint);
	}

	private static boolean drawSprite(int[] pixels, TextureAtlasSprite sprite, int tint) {
		NativeImage image = loadBlockImage(sprite.contents().name());
		if (image == null) {
			return false;
		}

		int width = image.getWidth();
		int height = image.getHeight();
		for (int y = 0; y < CamoPainter.FACE; y++) {
			int sourceY = y * height / CamoPainter.FACE;
			for (int x = 0; x < CamoPainter.FACE; x++) {
				int sourceX = x * width / CamoPainter.FACE;
				CamoPainter.over(pixels, y * CamoPainter.FACE + x, image.getPixel(sourceX, sourceY), tint);
			}
		}
		return true;
	}

	private static int tintFor(Level level, BlockState state, BlockPos pos, int index) {
		BlockTintSource source = Minecraft.getInstance().getBlockColors().getTintSource(state, index);
		if (source == null) {
			return 0xFFFFFF;
		}
		return tint(source, level, state, pos, false) & 0xFFFFFF;
	}

	private static int particleTint(Level level, BlockState state, BlockPos pos) {
		BlockTintSource source = Minecraft.getInstance().getBlockColors().getTintSource(state, 0);
		if (source == null) {
			return 0xFFFFFF;
		}
		return tint(source, level, state, pos, true) & 0xFFFFFF;
	}

	private static int tint(BlockTintSource source, Level level, BlockState state, BlockPos pos, boolean particle) {
		if (level instanceof BlockAndTintGetter view) {
			return particle ? source.colorAsTerrainParticle(state, view, pos) : source.colorInWorld(state, view, pos);
		}
		return source.color(state);
	}

	/// Which face of a block the mob is looking at, given where that block sits.
	private static Direction faceOf(Spot spot) {
		if (spot.dy() < 0) {
			return Direction.UP;
		}

		int across = Math.abs(spot.dx());
		int up = Math.abs(spot.dy());
		int forward = Math.abs(spot.dz());
		if (across == 0 && forward == 0) {
			return Direction.UP;
		}
		if (up >= across && up >= forward) {
			return spot.dy() > 0 ? Direction.DOWN : Direction.UP;
		}
		if (across >= forward) {
			return spot.dx() > 0 ? Direction.WEST : Direction.EAST;
		}
		return spot.dz() > 0 ? Direction.NORTH : Direction.SOUTH;
	}

	private static List<Spot> buildSpots() {
		List<Spot> spots = new ArrayList<>();
		for (int dy = -1; dy <= CEILING; dy++) {
			double level = LEVEL_WEIGHTS[dy + 1];
			for (int dx = -RADIUS; dx <= RADIUS; dx++) {
				for (int dz = -RADIUS; dz <= RADIUS; dz++) {
					double spread = Math.max(Math.abs(dx), Math.abs(dz));
					spots.add(new Spot(dx, dy, dz, level / (1.0 + spread)));
				}
			}
		}
		return List.copyOf(spots);
	}

	private static @Nullable NativeImage loadBlockImage(Identifier spriteName) {
		NativeImage cached = BLOCK_IMAGES.get(spriteName);
		if (cached != null) {
			return cached;
		}

		Identifier file = Identifier.fromNamespaceAndPath(spriteName.getNamespace(), "textures/" + spriteName.getPath() + ".png");
		try (InputStream stream = Minecraft.getInstance().getResourceManager().open(file)) {
			NativeImage image = NativeImage.read(stream);
			BLOCK_IMAGES.put(spriteName, image);
			return image;
		} catch (IOException exception) {
			return null;
		}
	}

	private static @Nullable int[] original() {
		if (originalPixels != null) {
			return originalPixels;
		}

		try (InputStream stream = Minecraft.getInstance().getResourceManager().open(ORIGINAL_TEXTURE)) {
			NativeImage image = NativeImage.read(stream);
			originalPixels = pixels(image);
			image.close();
			return originalPixels;
		} catch (IOException exception) {
			Silverfishyr.LOGGER.warn("Could not read Silverfishyr skin for camouflage", exception);
			return null;
		}
	}

	private static int[] pixels(NativeImage image) {
		int[] out = new int[image.getWidth() * image.getHeight()];
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				out[y * image.getWidth() + x] = image.getPixel(x, y);
			}
		}
		return out;
	}

	static void release(int entityId) {
		Entry entry = ENTRIES.remove(entityId);
		if (entry == null) {
			return;
		}
		Minecraft.getInstance().getTextureManager().release(entry.id);
		entry.texture.close();
	}

	private record Spot(int dx, int dy, int dz, double weight) {}

	private static final class Entry {
		final Identifier id;
		final DynamicTexture texture;
		float lastCamo = -1.0F;
		BlockPos lastFloor = BlockPos.ZERO;
		int lastSignature = 0;

		Entry(Identifier id, DynamicTexture texture) {
			this.id = id;
			this.texture = texture;
		}
	}
}
