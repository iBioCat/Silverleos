package com.ibiocat.silverfishyr.entity;

import com.ibiocat.silverfishyr.registry.ModEffects;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;

/// The three gases an Ionic can be made of.
///
/// Colour is not decoration: it is the only warning the player gets about which debuff
/// the cloud carries, so the variant travels in synched data, survives a save/load, and
/// picks both the effect and the texture.
///
/// The numbers are the **average colour of the skin itself**, measured by
/// `tools/ionic-colors.py`. They used to be picked by eye, and by eye they drifted: the
/// haze around the mob came out a different colour from the mob — Dima, 25 Nov: "спирали
/// вокруг него — его цвета должны быть". Measuring the texture is the only answer that
/// stays true when Dima repaints the skin; re-run the tool after an export and paste the
/// three values.
public enum IonicVariant {
	SUFFOCATION("ionic", 0x20E7BE),
	VENOM("ionic_venom", 0x8820E8),
	CORROSION("ionic_sulfur", 0xE88D20);

	private static final IonicVariant[] VALUES = values();

	private final String texture;
	private final int color;

	IonicVariant(String texture, int color) {
		this.texture = texture;
		this.color = color;
	}

	/// File name stem under `textures/entity/` — the model appends the extension.
	public String texture() {
		return this.texture;
	}

	/// Tint used for this gas's particles, so ambient haze matches the debuff colour.
	///
	/// `0xRRGGBB`, the same form [MobEffect] wants for its icon: a particle colour needs
	/// the alpha byte on top, so hand it to `ARGB#opaque` before creating the particle.
	public int color() {
		return this.color;
	}

	public Holder<MobEffect> effect() {
		return switch (this) {
			case SUFFOCATION -> ModEffects.SUFFOCATION;
			case VENOM -> ModEffects.VENOM;
			case CORROSION -> ModEffects.CORROSION;
		};
	}

	/// Clamps unknown ids instead of throwing: a save from a future version should open.
	public static IonicVariant byId(int id) {
		if (id < 0 || id >= VALUES.length) {
			return SUFFOCATION;
		}
		return VALUES[id];
	}
}
