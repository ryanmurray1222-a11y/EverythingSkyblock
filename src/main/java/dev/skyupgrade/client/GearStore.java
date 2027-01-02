package dev.skyupgrade.client;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;

import net.fabricmc.loader.api.FabricLoader;

import dev.skyupgrade.core.MenuReader;
import dev.skyupgrade.core.OwnedItem;
import dev.skyupgrade.core.Player;

/** Remembers the gear seen on each SkyBlock profile, in config/skyupgrade/gear.json. */
final class GearStore {
	static final Path FOLDER = FabricLoader.getInstance().getConfigDir().resolve("skyupgrade");
	private static final Path FILE = FOLDER.resolve("gear.json");
	private static final Gson GSON = new Gson();

	static final class Profile {
		/** Menu title to the items seen in it. Opening a menu again replaces its list, so sold items disappear. */
		Map<String, List<OwnedItem>> menus = new LinkedHashMap<>();
		Map<String, Integer> levels = new HashMap<>();
		/** Attribute name to level, including level 0 for the ones seen but not unlocked. */
		Map<String, Integer> attributes = new HashMap<>();
	}

	private static final class Saved {
		String current = "default";
		Map<String, Profile> profiles = new HashMap<>();
	}

	private static Saved saved = new Saved();
	private static boolean changed;

	private GearStore() {
	}

	static Profile profile() {
		return saved.profiles.computeIfAbsent(saved.current, id -> new Profile());
	}

	static void switchProfile(String id) {
		if (id.equals(saved.current)) return;
		saved.current = id;
		changed = true;
	}

	static void put(String menu, List<OwnedItem> items) {
		profile().menus.put(menu, items);
		changed = true;
	}

	/** Adds to what a menu had before. For menus whose pages all share one title. */
	static void merge(String menu, List<OwnedItem> items) {
		Map<String, OwnedItem> unique = new LinkedHashMap<>();
		profile().menus.getOrDefault(menu, List.of()).forEach(item -> unique.put(item.key(), item));
		items.forEach(item -> unique.put(item.key(), item));
		put(menu, List.copyOf(unique.values()));
	}

	static Player player() {
		Profile profile = profile();
		Player player = new Player(allItems(), profile.levels);
		player.attributes = profile.attributes;
		player.petsRead = MenuReader.hasRead(MenuReader.PETS, profile.menus.keySet());
		player.accessoriesRead = MenuReader.hasRead(MenuReader.ACCESSORIES, profile.menus.keySet());
		return player;
	}

	static void markChanged() {
		changed = true;
	}

	/** Every known item once, even if it was seen in several menus. */
	static Collection<OwnedItem> allItems() {
		Map<String, OwnedItem> unique = new LinkedHashMap<>();
		profile().menus.values().forEach(items -> items.forEach(item -> unique.put(item.key(), item)));
		return unique.values();
	}

	static void load() {
		if (!Files.exists(FILE)) return;
		try (Reader reader = Files.newBufferedReader(FILE)) {
			Saved read = GSON.fromJson(reader, Saved.class);
			if (read != null && read.profiles != null && read.current != null) saved = read;
		} catch (IOException | JsonParseException e) {
			UpgradeModule.LOGGER.warn("Could not read saved gear, starting fresh", e);
		}
	}

	static void save() {
		if (!changed) return;
		changed = false;
		try {
			Files.createDirectories(FOLDER);
			try (Writer writer = Files.newBufferedWriter(FILE)) {
				GSON.toJson(saved, writer);
			}
		} catch (IOException e) {
			UpgradeModule.LOGGER.warn("Could not save gear", e);
		}
	}
}
