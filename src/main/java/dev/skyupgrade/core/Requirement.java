package dev.skyupgrade.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Something needed to use an item.
 *
 * @param key   the level to compare, such as "MINING" or "HOTM", or empty if the mod can't check it
 * @param level the level needed
 * @param text  how to show it to the player
 */
public record Requirement(String key, int level, String text) {
	public enum State { MET, UNKNOWN, NOT_MET }

	static final String AT_LEAST = "AT_LEAST_";
	private static final List<String> KUUDRA_TIERS = List.of("NONE", "HOT", "BURNING", "FIERY", "INFERNAL");

	public State check(Map<String, Integer> levels) {
		Integer have = key.isEmpty() ? null : levels.get(key);
		// Owning gear that needs a level shows the player has at least that much.
		if (have == null) return !key.isEmpty() && levels.getOrDefault(AT_LEAST + key, 0) >= level ? State.MET : State.UNKNOWN;
		return have >= level ? State.MET : State.NOT_MET;
	}

	public static Requirement level(String key, int level) {
		return new Requirement(key, level, pretty(key) + " " + level);
	}

	static List<Requirement> parseAll(JsonObject item) {
		List<Requirement> out = new ArrayList<>();
		if (item.has("requirements") && item.get("requirements").isJsonArray()) {
			for (JsonElement element : item.getAsJsonArray("requirements")) {
				if (element.isJsonObject()) out.add(parse(element.getAsJsonObject()));
			}
		}
		return out;
	}

	private static Requirement parse(JsonObject json) {
		String type = Json.string(json, "type", "");
		int level = (int) Json.number(json, "level", Json.number(json, "tier", 0));
		return switch (type) {
			case "SKILL" -> level(Json.string(json, "skill", "").toUpperCase(Locale.ROOT), level);
			case "HEART_OF_THE_MOUNTAIN" -> level("HOTM", level);
			case "SLAYER" -> new Requirement("SLAYER_" + Json.string(json, "slayer_boss_type", "").toUpperCase(Locale.ROOT), level,
					pretty(Json.string(json, "slayer_boss_type", "")) + " slayer " + level);
			case "DUNGEON_SKILL" -> level("CATACOMBS", level);
			case "DUNGEON_TIER" -> {
				boolean master = Json.string(json, "dungeon_type", "").startsWith("MASTER");
				yield new Requirement(master ? "MASTER_FLOOR" : "FLOOR", level, (master ? "Master Mode floor " : "Catacombs floor ") + level);
			}
			case "KUUDRA_COMPLETION" -> {
				String tier = Json.string(json, "kuudra_tier", "NONE");
				yield new Requirement("KUUDRA", KUUDRA_TIERS.indexOf(tier) + 1, (tier.equals("NONE") ? "Basic" : pretty(tier)) + " Kuudra");
			}
			// Only one of several options is needed, so the mod can't say for sure: show it as a note.
			case "ONE_OF" -> new Requirement("", 0, "Special requirement");
			default -> new Requirement("", level, level > 0 ? pretty(type) + " " + level : pretty(type));
		};
	}

	static String pretty(String key) {
		if (key.equals("HOTM")) return "HotM";
		StringBuilder out = new StringBuilder();
		for (String word : key.toLowerCase(Locale.ROOT).split("_")) {
			if (word.isEmpty()) continue;
			if (!out.isEmpty()) out.append(' ');
			out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
		}
		return out.toString();
	}
}
