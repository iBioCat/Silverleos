package com.ibiocat.silverfishyr.registry;

import com.ibiocat.silverfishyr.Silverfishyr;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;

import java.util.function.Function;

/// Holder and registration point for this mod's items.
public final class ModItems {
	public static final Item SILVERFISHYR_SPAWN_EGG = register(
			"silverfishyr_spawn_egg",
			SpawnEggItem::new,
			new Item.Properties().spawnEgg(ModEntities.SILVERFISHYR)
	);

	/// Sprite-only item: ThrownItemRenderer draws this for the spit projectile.
	public static final Item SILVERFISHYR_SPIT = register(
			"silverfishyr_spit",
			Item::new,
			new Item.Properties()
	);

	public static final Item IONIC_SPAWN_EGG = register(
			"ionic_spawn_egg",
			SpawnEggItem::new,
			new Item.Properties().spawnEgg(ModEntities.IONIC)
	);

	public static final Item HOLLYPHANT_SPAWN_EGG = register(
			"hollyphant_spawn_egg",
			SpawnEggItem::new,
			new Item.Properties().spawnEgg(ModEntities.HOLLYPHANT)
	);

	private ModItems() {}

	public static void initialize() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS)
				.register(tab -> {
					tab.accept(SILVERFISHYR_SPAWN_EGG);
					tab.accept(IONIC_SPAWN_EGG);
					tab.accept(HOLLYPHANT_SPAWN_EGG);
				});
	}

	private static Item register(String name, Function<Item.Properties, Item> factory, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Silverfishyr.id(name));
		Item item = factory.apply(properties.setId(key));
		return Registry.register(BuiltInRegistries.ITEM, key, item);
	}
}
