package dev.skyupgrade.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * How to score a setup for one skill. Loaded from skills.json.
 * The score is every factor multiplied together, so a 10% better score means about 10% better results.
 */
public final class SkillProfile {
	public String id = "";
	public String name = "";
	/** Heading the tab is listed under, and its short name there. */
	public String group = "Other";
	public String tab = "";
	/** Advice that can't be worked out from stats, such as which bait to use. */
	public List<String> tips = new ArrayList<>();
	/** Item categories that count as this skill's tool. */
	public List<String> tools = new ArrayList<>();
	/** Where this happens, such as "mineshaft". Some effects only work in certain places. */
	public List<String> places = new ArrayList<>();
	/** Stats from each point of the Accessory Power multiplier, for skills where powers help. */
	public Map<String, Double> power = Map.of();
	/** The exact tools that work, or empty for any. Lava rods can't fish in water, and some old rods are broken. */
	public List<String> toolIds = new ArrayList<>();
	/** Set for fishing, where the time per catch depends on Fishing Speed. */
	public Fishing fishing;
	/** For treasure, which is only rolled when no sea creature bites. */
	public boolean avoidSeaCreatures;
	/** False when tools are not interchangeable, such as a wheat hoe and a melon dicer. */
	public boolean toolSwap = true;
	/** Whether a new tool must have at least the breaking power of the current one. */
	public boolean breakingPower;
	/** Whether critical hits matter. */
	public boolean crit;
	/** How much critical damage matters, for classes that do more than deal damage. */
	public double critPow = 1;
	/** Set for slayers, which are scored by bosses an hour. */
	public Slayer slayer;
	/** The slayer tier to score, set by the advisor. */
	transient int tier = 1;
	/** Set for mages, whose damage comes from a weapon's ability. */
	public boolean ability;
	/** Happens in the Rift, where only Rift gear works. */
	public boolean rift;
	public List<Factor> factors = new ArrayList<>();

	public static final class Fishing {
		/** Fishing Speed at which a catch is instant. It differs between islands. */
		public double cap;
		/** Typical Fishing Speed from bait, pets and accessories. */
		public double base;
	}

	public static final class Factor {
		/** What a typical player has before gear. */
		public double base;
		public Map<String, Double> stats = Map.of();
		/** Largest useful total, or 0 for no limit. */
		public double cap;
		/** How much the factor matters: 1 is fully, 0.5 is about half. */
		public double pow = 1;
	}

	/** What the game calls Combat Stats, which some effects raise together. */
	private static final List<String> COMBAT_STATS = List.of("HEALTH", "DEFENSE", "STRENGTH", "INTELLIGENCE", "CRITICAL_CHANCE",
			"CRITICAL_DAMAGE", "ATTACK_SPEED", "FEROCITY", "ABILITY_DAMAGE_PERCENT");
	/** Typical amounts from skills and potions, which percent effects also raise. */
	private static final Map<String, Double> BASE_STATS = Map.of("HEALTH", 500.0, "DEFENSE", 100.0, "STRENGTH", 50.0,
			"INTELLIGENCE", 200.0, "CRITICAL_CHANCE", 30.0, "CRITICAL_DAMAGE", 50.0);
	private static final String ALL_COMBAT_STATS = "COMBAT_STATS_PERCENT";
	private static final String DEFENSE_TO_STRENGTH = "DEFENSE_TO_STRENGTH";
	private static final double MAX_STRENGTH_FROM_DEFENSE = 500;

	public boolean inDungeon() {
		return places.contains("dungeon");
	}

	/** Applies effects such as "+10% Combat Stats" or "+15% Strength", which depend on everything else worn. */
	private static Stats withPercents(Stats total) {
		Stats out = total;
		for (String stat : COMBAT_STATS) {
			double percent = total.get(ALL_COMBAT_STATS) + total.get(stat + "_PERCENT");
			if (percent == 0) continue;
			if (out == total) out = total.copy();
			out.add(stat, (total.get(stat) + BASE_STATS.getOrDefault(stat, 0.0)) * percent / 100);
		}
		double converted = total.get(DEFENSE_TO_STRENGTH);
		if (converted > 0) {
			if (out == total) out = total.copy();
			out.add("STRENGTH", Math.min((BASE_STATS.get("DEFENSE") + Math.max(0, out.get("DEFENSE"))) * converted / 100, MAX_STRENGTH_FROM_DEFENSE));
		}
		return out;
	}

	public double score(Stats unscaled) {
		Stats total = withPercents(unscaled);
		double score = 1;
		for (Factor factor : factors) {
			double value = factor.base;
			double fromStats = 0;
			for (var entry : factor.stats.entrySet()) fromStats += total.get(entry.getKey()) * entry.getValue();
			value += fishing == null ? fromStats : fromStats * fishingMultiplier(total);
			if (factor.cap > 0) value = Math.min(value, factor.cap);
			score *= Math.pow(Math.max(value, 1), factor.pow);
		}
		if (fishing != null) score /= secondsPerCatch(total);
		if (avoidSeaCreatures && total.get("NO_SEA_CREATURES") <= 0) {
			score *= 1 - Math.clamp(20 + total.get("SEA_CREATURE_CHANCE"), 0, 95) / 100;
		}
		if (crit) {
			// The Terminator divides Crit Chance by 4.
			double chance = Math.clamp((30 + total.get("CRITICAL_CHANCE")) / (1 + total.get("CRIT_CHANCE_DIVISOR")), 0, 100) / 100;
			score *= Math.pow(1 + chance * Math.max(0, 50 + total.get("CRITICAL_DAMAGE")) / 100, critPow);
		}
		if (ability) score *= abilityDamage(total);
		if (slayer != null) score *= slayer.estimate(total, tier, rift).perHour();
		return score;
	}

	/**
	 * The wait is random between 200 ticks and a maximum of 400, which Lure shortens. Fishing Speed then cuts it in
	 * proportion to the island's cap. After that the fish swims up, which only Quick Bite speeds up.
	 */
	private double secondsPerCatch(Stats total) {
		double longest = 400 - 2 * Math.min(total.get("LURE"), 100);
		double wait = (200 + longest) / 2 / 20;
		wait *= 1 - Math.clamp((fishing.base + total.get("FISHING_SPEED") * fishingMultiplier(total)) / fishing.cap, 0, 1);
		wait *= 1 - Math.min(total.get("INSTANT_BITE"), 100) / 100;
		double swim = 2.5 * (1 - Math.min(total.get("QUICK_BITE"), 100) / 100);
		double recast = 1;
		return wait + swim + recast;
	}

	private static double abilityDamage(Stats total) {
		double base = total.get("ABILITY_BASE") > 0 ? total.get("ABILITY_BASE") : 300;
		double scaling = total.get("ABILITY_SCALING") > 0 ? total.get("ABILITY_SCALING") : 0.3;
		return base * (1 + (BASE_STATS.get("INTELLIGENCE") + Math.max(0, total.get("INTELLIGENCE"))) / 100 * scaling)
				* (1 + total.get("ABILITY_DAMAGE_PERCENT") / 100);
	}

	/** Damage of one melee hit, or 0 where that isn't the point. */
	double hitDamage(Stats total) {
		return places.contains("melee") ? Slayer.hitDamage(withPercents(total)) : 0;
	}

	/** Estimates each slayer tier. */
	Slayer.Estimate estimate(Stats total, int number) {
		return slayer.estimate(withPercents(total), number, rift);
	}

	int bestTier(Stats total, Map<String, Integer> levels) {
		return slayer.bestTier(withPercents(total), levels, rift);
	}

	/** Whether a stat makes any difference to this skill. */
	public boolean uses(String stat) {
		if (slayer != null && (rift ? stat.equals("RIFT_DAMAGE") : Slayer.DAMAGE_STATS.contains(stat))) return true;
		if (ability && List.of("ABILITY_BASE", "ABILITY_SCALING", "INTELLIGENCE", "ABILITY_DAMAGE_PERCENT").contains(stat)) return true;
		if (factors.stream().anyMatch(factor -> factor.stats.containsKey(stat))) return true;
		if (stat.equals(ALL_COMBAT_STATS)) return COMBAT_STATS.stream().anyMatch(this::uses);
		if (stat.equals(DEFENSE_TO_STRENGTH)) return uses("STRENGTH");
		if (stat.endsWith("_PERCENT") && COMBAT_STATS.contains(stat.replaceFirst("_PERCENT$", ""))
				&& uses(stat.replaceFirst("_PERCENT$", ""))) return true;
		if (crit && (stat.equals("CRITICAL_CHANCE") || stat.equals("CRITICAL_DAMAGE"))) return true;
		if (avoidSeaCreatures && (stat.equals("SEA_CREATURE_CHANCE") || stat.equals("NO_SEA_CREATURES"))) return true;
		return fishing != null && List.of("FISHING_SPEED", "FISHING_STATS_PERCENT", "LURE", "QUICK_BITE", "INSTANT_BITE").contains(stat);
	}

	/** An effect works if it isn't tied to a place, or if this is one of its places. */
	public boolean isIn(List<String> where) {
		return where.isEmpty() || where.stream().anyMatch(places::contains);
	}

	private static double fishingMultiplier(Stats total) {
		return 1 + total.get("FISHING_STATS_PERCENT") / 100;
	}

	public boolean allowsTool(String id) {
		return toolIds.isEmpty() || toolIds.contains(id);
	}
}
