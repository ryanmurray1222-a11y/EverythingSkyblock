package dev.skyupgrade.core;

import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** A bag of SkyBlock stats, keyed by Hypixel's upper-case stat names. */
public final class Stats {
	private static final Map<String, String> ALIASES = Map.of(
			"TROPHY_CHANCE", "TROPHY_FISH_CHANCE",
			"CRIT_CHANCE", "CRITICAL_CHANCE",
			"CRIT_DAMAGE", "CRITICAL_DAMAGE",
			"SPEED", "WALK_SPEED",
			"BONUS_ATTACK_SPEED", "ATTACK_SPEED",
			"ABILITY_DAMAGE", "ABILITY_DAMAGE_PERCENT",
			"HUNTER_FORTUNE", "HUNTING_FORTUNE");

	private final Map<String, Double> values = new TreeMap<>();

	/** Different sources spell stats differently: "crit_damage", "Crit Damage", "CRITICAL_DAMAGE". */
	public static String normalize(String name) {
		String key = name.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
		return ALIASES.getOrDefault(key, key);
	}

	public double get(String stat) {
		return values.getOrDefault(stat, 0.0);
	}

	public Stats add(String stat, double amount) {
		values.merge(normalize(stat), amount, Double::sum);
		return this;
	}

	public Stats add(Stats other, double scale) {
		other.values.forEach((stat, amount) -> values.merge(stat, amount * scale, Double::sum));
		return this;
	}

	public Stats add(Stats other) {
		return add(other, 1);
	}

	public Stats minus(Stats other) {
		return copy().add(other, -1);
	}

	public Stats copy() {
		return new Stats().add(this, 1);
	}

	public Map<String, Double> asMap() {
		return values;
	}
}
