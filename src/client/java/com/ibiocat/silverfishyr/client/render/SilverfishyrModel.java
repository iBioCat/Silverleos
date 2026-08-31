package com.ibiocat.silverfishyr.client.render;

import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.base.GeoRenderState;
import com.ibiocat.silverfishyr.Silverfishyr;
import com.ibiocat.silverfishyr.entity.SilverfishyrEntity;
import net.minecraft.resources.Identifier;

/// GeckoLib model binding for Silverfishyr.
///
/// [DefaultedEntityGeoModel] resolves the asset paths from the given base id:
///
///   - model: `assets/silverfishyr/geckolib/models/entity/silverfishyr.geo.json`
///   - animations: `assets/silverfishyr/geckolib/animations/entity/silverfishyr.animation.json`
///   - texture: `assets/silverfishyr/textures/entity/silverfishyr.png`
///
/// When camouflaged, [getTextureResource] swaps in a dynamic collage of nearby
/// block textures captured on the render state.
public class SilverfishyrModel extends DefaultedEntityGeoModel<SilverfishyrEntity> {
	public SilverfishyrModel() {
		super(Silverfishyr.id("silverfishyr"));
	}

	@Override
	public Identifier getTextureResource(GeoRenderState renderState) {
		if (renderState.hasGeckolibData(CamouflageTextures.TEXTURE_TICKET)) {
			return renderState.getGeckolibData(CamouflageTextures.TEXTURE_TICKET);
		}
		return super.getTextureResource(renderState);
	}
}
