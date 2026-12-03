package com.ibiocat.silverfishyr.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.ibiocat.silverfishyr.Silverfishyr;
import com.ibiocat.silverfishyr.registry.ModEntities;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

/// On-disk switches for natural spawning, stored in `config/silverfishyr.json`.
///
/// A mob switched off is not removed from the game: every natural spawn attempt fails the
/// check and that is all. Spawn eggs, `/summon` and any future spawner keep working, which
/// is the whole point of a switch — testing the mob does not require turning it back on.
///
/// That same property is what makes the switch usable at runtime: the spawn predicate runs
/// per attempt, so flipping a value takes effect at the next tick, with no world reload.
///
/// Two representations are kept on purpose. The [JsonObject] `root` is the file, edits
/// included, and it is the only thing ever written back — so a key this version does not
/// know yet survives a save instead of vanishing. [enabled] is a by-type cache for the
/// predicate, which runs on chunk-generation threads and must not touch the object graph.
public final class SilverfishyrConfig {
	private static final String FILE_NAME = "silverfishyr.json";
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/// Bumped when the meaning of a key changes, never for a key merely being added.
	private static final int FORMAT = 1;

	private static JsonObject root;

	/// Immutable snapshot: replaced whole on every change, so a reader on a worker thread
	/// sees either the old map or the new one and never a half-built one.
	private static volatile Map<EntityType<?>, Boolean> enabled = Map.of();

	private SilverfishyrConfig() {}

	/// `config/silverfishyr.json` — the game directory's `config` folder, same as any other mod.
	public static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
	}

	/// Reads the file, adds switches this version knows and the file does not, and rebuilds
	/// the spawn-time cache. Called once at startup and again whenever the settings screen
	/// opens, so a hand-edited file is picked up without restarting.
	public static void load() {
		List<EntityType<?>> mobs = ModEntities.mobs();
		// Remembered so reopening the screen does not print the same summary to the log
		// again: the line is for the server owner, not a ticker.
		Map<EntityType<?>, Boolean> before = enabled;

		Path path = path();
		JsonObject parsed = read(path);

		if (parsed == null) {
			root = defaults(mobs);
			// A missing file is written once, so the player has something to edit. A file
			// that exists but does not parse is left exactly as it is: overwriting it would
			// destroy the content that needs fixing.
			if (!Files.exists(path)) {
				save();
			}
		} else {
			root = parsed;
			if (fill(parsed, mobs)) {
				save();
			}
		}

		cache(mobs);
		if (!before.equals(enabled)) {
			log(mobs);
		}
	}

	/// Whether the mob may spawn naturally. Unknown types default to yes: a mob added later
	/// must not arrive silently disabled because nobody wrote a switch for it.
	public static boolean isSpawnEnabled(EntityType<?> type) {
		return enabled.getOrDefault(type, true);
	}

	/// Flips one switch, saves immediately and updates the cache the spawn predicate reads.
	///
	/// Saving here rather than on screen close means a crash, Alt+F4 or a closed laptop lid
	/// cannot lose the player's choice.
	public static void setSpawnEnabled(EntityType<?> type, boolean on) {
		if (root == null) {
			load();
		}

		String id = id(type);
		section(root).addProperty(id, on);

		Map<EntityType<?>, Boolean> fresh = new HashMap<>(enabled);
		fresh.put(type, on);
		enabled = Map.copyOf(fresh);

		save();
		Silverfishyr.LOGGER.info("Natural spawn for {}: {}", id, on ? "on" : "off");
	}

	/// Writes `root` back to disk. A failure is logged, not thrown: losing the file is bad,
	/// but taking the game down in the middle of a spawn attempt is worse.
	public static void save() {
		JsonObject snapshot = root;
		if (snapshot == null) {
			return;
		}

		Path path = path();
		try {
			Files.createDirectories(path.getParent());
			try (Writer writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
				GSON.toJson(snapshot, writer);
			}
		} catch (IOException failure) {
			Silverfishyr.LOGGER.warn("Не удалось записать {}: {}", path, failure.getMessage());
		}
	}

	private static JsonObject read(Path path) {
		if (!Files.isRegularFile(path)) {
			return null;
		}

		try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
			JsonElement parsed = JsonParser.parseReader(reader);
			if (!parsed.isJsonObject()) {
				Silverfishyr.LOGGER.warn("{}: ожидался объект JSON верхнего уровня", path);
				return null;
			}
			return parsed.getAsJsonObject();
		} catch (IOException | JsonParseException failure) {
			Silverfishyr.LOGGER.warn("Не удалось прочитать {}: {}", path, failure.getMessage());
			return null;
		}
	}

	private static JsonObject defaults(List<EntityType<?>> mobs) {
		JsonObject fresh = new JsonObject();
		fresh.addProperty("version", FORMAT);
		JsonObject section = new JsonObject();
		for (EntityType<?> mob : mobs) {
			section.addProperty(id(mob), true);
		}
		fresh.add("mobs", section);
		return fresh;
	}

	/// Adds what is missing and repairs what is not a boolean, reporting whether anything
	/// changed so [load] can decide to write the file back.
	private static boolean fill(JsonObject target, List<EntityType<?>> mobs) {
		boolean changed = false;

		if (!target.has("version")) {
			target.addProperty("version", FORMAT);
			changed = true;
		}

		JsonObject section = section(target);
		for (EntityType<?> mob : mobs) {
			String id = id(mob);
			JsonElement value = section.get(id);

			if (value == null) {
				section.addProperty(id, true);
				changed = true;
			} else if (!isBoolean(value)) {
				// Quietly defaulting would leave a file that says one thing and behaves
				// another; say so and repair it in place.
				Silverfishyr.LOGGER.warn("{}: значение {} не true/false, считаю true", FILE_NAME, id);
				section.addProperty(id, true);
				changed = true;
			}
		}

		return changed;
	}

	private static JsonObject section(JsonObject target) {
		JsonElement section = target.get("mobs");
		if (section != null && section.isJsonObject()) {
			return section.getAsJsonObject();
		}

		JsonObject fresh = new JsonObject();
		target.add("mobs", fresh);
		return fresh;
	}

	private static void cache(List<EntityType<?>> mobs) {
		JsonObject section = section(root);
		Map<EntityType<?>, Boolean> fresh = new HashMap<>();
		for (EntityType<?> mob : mobs) {
			JsonElement value = section.get(id(mob));
			fresh.put(mob, isBoolean(value) && value.getAsBoolean());
		}
		enabled = Map.copyOf(fresh);
	}

	private static boolean isBoolean(JsonElement value) {
		return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean();
	}

	/// The registry path is the config key, so a mob's switch can never drift away from the
	/// mob it belongs to.
	private static String id(EntityType<?> type) {
		Identifier key = EntityType.getKey(type);
		return key == null ? type.getDescriptionId() : key.getPath();
	}

	/// One line in the log, so a server owner can tell from the console what is switched off
	/// without opening the file.
	private static void log(List<EntityType<?>> mobs) {
		StringJoiner summary = new StringJoiner(", ");
		for (EntityType<?> mob : mobs) {
			summary.add(id(mob) + '=' + (isSpawnEnabled(mob) ? "on" : "off"));
		}
		Silverfishyr.LOGGER.info("Natural spawn: {}", summary);
	}
}
