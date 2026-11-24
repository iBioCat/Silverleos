package com.ibiocat.silverfishyr.client.render;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.base.GeoRenderState;
import com.ibiocat.silverfishyr.Silverfishyr;
import com.ibiocat.silverfishyr.entity.IonicEntity;
import com.ibiocat.silverfishyr.entity.IonicVariant;
import net.minecraft.resources.Identifier;

/// GeckoLib model for the Ionic, with one texture per gas.
///
/// Geometry and animations stay shared: only the skin changes with the variant, because a
/// player has to read the colour to know which debuff is coming. The variant is put into
/// the render state by [IonicRenderer] and read back here — the model never touches the
/// entity, which is how 26.x render states are meant to work.
public class IonicGeoModel extends DefaultedEntityGeoModel<IonicEntity> {
	public static final DataTicket<Integer> VARIANT = DataTicket.create("ionic_variant", Integer.class);

	public IonicGeoModel() {
		super(Silverfishyr.id("ionic"));
	}

	@Override
	public Identifier getTextureResource(GeoRenderState state) {
		IonicVariant variant = IonicVariant.byId(state.getOrDefaultGeckolibData(VARIANT, 0));
		return Silverfishyr.id("textures/entity/" + variant.texture() + ".png");
	}
}
