package com.ibiocat.silverfishyr.client.render;

import com.ibiocat.silverfishyr.Silverfishyr;
import com.ibiocat.silverfishyr.registry.ModEffects;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.monster.silverfish.SilverfishModel;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/// Draws tiny silverfish running over a player who has the itch debuff.
///
/// Each mite travels an ellipse wrapped around a body part, so it circles the torso,
/// the head or a limb instead of hopping between fixed spots. The model is turned so
/// its belly faces the body and its length follows the direction of travel: the mite
/// lies flat on the skin and crawls along it.
///
/// The ellipse is in the part's own space, where one unit is one block. Radii are the
/// half-size of the body part plus a hair, which puts the mite on the surface rather
/// than inside it.
public class ItchCrawlerLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	private static final Identifier CRAWLER_TEXTURE = Silverfishyr.id("textures/entity/itch_crawler.png");

	/// Vanilla silverfish is half a block long; this brings it down to a few centimetres.
	private static final float MITE_SCALE = 0.30F;
	/// How fast a mite swings back and forth around its spot.
	private static final float TURN_SPEED = 0.045F;
	/// Half-width of that patrol, in radians: about 60 degrees to each side.
	private static final float ARC = 1.05F;

	/// Wraps: body part, radius x/z, height on the part, spot on the part, own rhythm.
	/// Each mite patrols a patch of skin around its spot rather than lapping the whole body.
	private static final Mite[] MITES = {
			new Mite(Part.TORSO, 0.28F, 0.17F, -0.28F, 0.0F, 0.9F),
			new Mite(Part.TORSO, 0.28F, 0.17F, -0.52F, 2.4F, 1.4F),
			new Mite(Part.TORSO, 0.28F, 0.17F, -0.15F, 4.3F, 1.1F),
			new Mite(Part.HEAD, 0.28F, 0.28F, -0.25F, 1.2F, 1.3F),
			new Mite(Part.RIGHT_LEG, 0.16F, 0.16F, -0.32F, 3.4F, 1.0F),
			new Mite(Part.LEFT_ARM, 0.16F, 0.16F, -0.30F, 5.2F, 1.2F),
	};

	private final SilverfishModel miteModel = new SilverfishModel(SilverfishModel.createBodyLayer().bakeRoot());

	public ItchCrawlerLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
		super(parent);
	}

	@Override
	public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		AbstractClientPlayer player = findPlayer(state);
		if (player == null || !player.hasEffect(ModEffects.ITCH)) {
			return;
		}

		PlayerModel playerModel = getParentModel();
		for (int i = 0; i < MITES.length; i++) {
			Mite mite = MITES[i];
			ModelPart part = mite.part().of(playerModel);
			if (part == null) {
				continue;
			}

			// Patrol, not orbit: the angle swings around the spot, so the mite keeps
			// retracing a patch of skin the way a real insect does.
			float swing = Mth.sin(state.ageInTicks * TURN_SPEED + mite.phase());
			float angle = mite.phase() + swing * ARC;
			float travel = Mth.cos(state.ageInTicks * TURN_SPEED + mite.phase());
			float sin = Mth.sin(angle);
			float cos = Mth.cos(angle);

			// Point on the ellipse wrapped around the part, plus a slow vertical wander so
			// the mite does not trace the same ring forever.
			float x = mite.radiusX() * sin;
			float z = mite.radiusZ() * cos;
			float y = mite.baseY() + Mth.sin(state.ageInTicks * 0.045F + mite.wobblePhase()) * 0.13F;

			// Outward normal of the ellipse, and the tangent the mite is running along.
			Vector3f normal = new Vector3f(sin / mite.radiusX(), 0.0F, cos / mite.radiusZ()).normalize();
			Vector3f forward = new Vector3f(cos * mite.radiusX(), 0.0F, -sin * mite.radiusZ()).normalize();
			if (travel < 0.0F) {
				forward.negate();
			}
			Vector3f right = new Vector3f(normal).cross(forward).normalize();

			// Model axes: +X right, +Y up (dorsal), -Z forward. Mapping dorsal onto the
			// surface normal and forward onto the tangent lays the mite belly-down.
			Matrix3f basis = new Matrix3f();
			basis.setColumn(0, right);
			basis.setColumn(1, normal);
			basis.setColumn(2, new Vector3f(forward).negate());
			Quaternionf orientation = new Quaternionf().setFromNormalized(basis);

			pose.pushPose();
			part.translateAndRotate(pose);
			pose.translate(x, y, z);
			pose.mulPose(orientation);
			pose.scale(MITE_SCALE, MITE_SCALE, MITE_SCALE);
			// Vanilla helper: the same call the armour and sheep-wool layers use, which is
			// the only path that actually binds the texture in the 26.x submit pipeline.
			renderColoredCutoutModel(this.miteModel, CRAWLER_TEXTURE, pose, collector, light, state, -1, i);
			pose.popPose();
		}
	}

	/// Render states carry no entity reference, so the player is looked up by position.
	/// Player counts are tiny, and this avoids a mixin just to pass one boolean.
	private static AbstractClientPlayer findPlayer(AvatarRenderState state) {
		Level level = Minecraft.getInstance().level;
		if (level == null) {
			return null;
		}
		for (AbstractClientPlayer candidate : ((net.minecraft.client.multiplayer.ClientLevel) level).players()) {
			if (candidate.distanceToSqr(state.x, state.y, state.z) < 0.5D) {
				return candidate;
			}
		}
		return null;
	}

	private enum Part {
		HEAD, TORSO, RIGHT_LEG, LEFT_ARM;

		ModelPart of(PlayerModel model) {
			return switch (this) {
				case HEAD -> model.head;
				case TORSO -> model.body;
				case RIGHT_LEG -> model.rightLeg;
				case LEFT_ARM -> model.leftArm;
			};
		}
	}

	private record Mite(Part part, float radiusX, float radiusZ, float baseY, float phase, float wobblePhase) {}
}
