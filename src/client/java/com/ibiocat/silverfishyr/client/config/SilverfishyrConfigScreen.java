package com.ibiocat.silverfishyr.client.config;

import com.ibiocat.silverfishyr.config.SilverfishyrConfig;
import com.ibiocat.silverfishyr.registry.ModEntities;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;

import java.util.ArrayList;
import java.util.List;

/// The mod's only settings screen: one switch per registered mob.
///
/// Every click is saved the moment it happens ([SilverfishyrConfig#setSpawnEnabled]), so
/// the screen has no OK button to forget to press and nothing to lose when it is closed
/// with Escape.
///
/// In singleplayer this is the whole story. Connected to someone else's server it is not:
/// spawning is decided by the machine that owns the world, and a client cannot reach into
/// its config. The screen says so instead of pretending the switches work.
public final class SilverfishyrConfigScreen extends Screen {
	private static final int ROW_STEP = 24;
	private static final int DONE_WIDTH = 150;
	private static final int TEXT_WHITE = 0xFFFFFFFF;
	private static final int TEXT_DIM = 0xFFA0A0A0;

	private SilverfishyrConfigScreen() {
		super(Component.translatable("silverfishyr.config.title"));
	}

	public static void open(Minecraft client) {
		client.setScreen(new SilverfishyrConfigScreen());
	}

	@Override
	protected void init() {
		// Re-read the file: it may have been edited by hand, or on a server copied over,
		// since the game started.
		SilverfishyrConfig.load();

		List<EntityType<?>> mobs = ModEntities.mobs();
		List<Checkbox> switches = new ArrayList<>();
		int top = 52;

		for (int row = 0; row < mobs.size(); row++) {
			EntityType<?> mob = mobs.get(row);
			switches.add(Checkbox.builder(mob.getDescription(), this.font)
					.pos(0, top + row * ROW_STEP)
					.selected(SilverfishyrConfig.isSpawnEnabled(mob))
					.onValueChange((checkbox, value) -> SilverfishyrConfig.setSpawnEnabled(mob, value))
					.build());
		}

		// A checkbox is as wide as its label, so a fixed left edge would leave the block
		// off-centre under a centred title. Measure first, then hand every row the same
		// edge: rows that start at different x read as a mistake, not as a choice.
		int widest = 0;
		for (Checkbox checkbox : switches) {
			widest = Math.max(widest, checkbox.getWidth());
		}
		for (Checkbox checkbox : switches) {
			checkbox.setX(this.width / 2 - widest / 2);
			this.addRenderableWidget(checkbox);
		}

		this.addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> this.onClose())
				.bounds(this.width / 2 - DONE_WIDTH / 2, this.height - 40, DONE_WIDTH, 20)
				.build());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);

		graphics.centeredText(this.font, this.title, this.width / 2, 20, TEXT_WHITE);

		// The path matters more than it looks: it is the only way to change these switches
		// on a server, where there is no screen to click.
		graphics.centeredText(this.font,
				Component.translatable("silverfishyr.config.hint"),
				this.width / 2, this.height - 62, TEXT_DIM);
		graphics.centeredText(this.font,
				Component.translatable("silverfishyr.config.file", "config/" + SilverfishyrConfig.path().getFileName()),
				this.width / 2, this.height - 74, TEXT_DIM);

		if (!this.minecraft.hasSingleplayerServer()) {
			graphics.centeredText(this.font,
					Component.translatable("silverfishyr.config.remote").withStyle(ChatFormatting.YELLOW),
					this.width / 2, this.height - 90, TEXT_WHITE);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return true;
	}
}
