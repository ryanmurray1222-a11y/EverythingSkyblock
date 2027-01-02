package dev.skyupgrade.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Forgiving JSON reads, because other people's data changes shape without warning. */
final class Json {
	private Json() {
	}

	static String string(JsonObject json, String key, String fallback) {
		JsonElement value = json.get(key);
		return value != null && value.isJsonPrimitive() ? value.getAsString() : fallback;
	}

	static double number(JsonObject json, String key, double fallback) {
		return number(json.get(key), fallback);
	}

	static double number(JsonElement value, double fallback) {
		if (value == null || !value.isJsonPrimitive()) return fallback;
		try {
			return value.getAsDouble();
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	static JsonObject object(JsonObject json, String key) {
		JsonElement value = json.get(key);
		return value != null && value.isJsonObject() ? value.getAsJsonObject() : new JsonObject();
	}

	static Stats stats(JsonObject json) {
		Stats stats = new Stats();
		for (var entry : json.entrySet()) {
			JsonElement value = entry.getValue();
			// Dungeon items list one value per star. Use the first, which is the unstarred item.
			if (value.isJsonArray() && !value.getAsJsonArray().isEmpty()) value = value.getAsJsonArray().get(0);
			stats.add(entry.getKey(), number(value, 0));
		}
		return stats;
	}
}
