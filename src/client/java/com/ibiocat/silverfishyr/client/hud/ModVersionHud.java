package com.ibiocat.silverfishyr.client.hud;

import com.ibiocat.silverfishyr.Silverfishyr;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/// Paints the mod name and version into the top-left corner of the in-game HUD.
///
/// The version is read from the mod metadata, so it always matches the jar that is
/// actually loaded — no second copy of the number to forget to bump.
public final class ModVersionHud implements HudElement {
	/// Distance from the screen corner, in GUI pixels. Vanilla keeps its own HUD text
	/// at 2-4 px, so this sits on the same grid instead of floating on its own.
	private static final int MARGIN = 4;
	private static final int TEXT_COLOR = 0xFFFFFFFF;

	private final String label;

	private ModVersionHud(String label) {
		this.label = label;
	}

	/// Builds the overlay from `fabric.mod.json` (name) and the version that Gradle
	/// substitutes from `gradle.properties`, falling back to a dev label when metadata is missing.
	public static ModVersionHud fromMetadata() {
		String label = FabricLoader.getInstance()
				.getModContainer(Silverfishyr.MOD_ID)
				.map(container -> container.getMetadata().getName()
						+ " v" + container.getMetadata().getVersion().getFriendlyString())
				.orElse("Silverfishyr dev");
		return new ModVersionHud(label);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
		Minecraft minecraft = Minecraft.getInstance();

		// Fabric's HUD layers are not guaranteed to sit inside vanilla's own `hideGui`
		// guard, so F1 is checked by hand — otherwise the label survives screenshots.
		if (minecraft.options.hideGui) {
			return;
		}

		// F3 prints its own column of text into this exact corner: two labels on top of
		// each other read as garbage, and the debug screen already lists every mod version.
		if (minecraft.getDebugOverlay() != null && minecraft.getDebugOverlay().showDebugScreen()) {
			return;
		}

		Font font = minecraft.font;
		graphics.text(font, label, MARGIN, MARGIN, TEXT_COLOR);
	}
}
