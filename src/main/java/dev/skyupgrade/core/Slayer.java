package dev.skyupgrade.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Estimates how many bosses an hour a setup can do. Each quest is filling the Combat XP bar, killing the boss and
 * starting again. Extra damage shortens the fight, while Combat Wisdom shortens the filling.
 */
public final class Slayer {
	/** As Hypixel names it, such as "zombie". */
	public String type = "";
	/** Seconds to claim, restart and get back to the mobs. */
	public double overhead = 10;
	/** What Ferocity is divided by against the boss's health. Hits on its shield still count in full. */
	public double ferocityDivisor = 1;
	public List<Mob> mobs = new ArrayList<>();
	public List<Tier> tiers = new ArrayList<>();

	public static final class Mob {
		public String name = "";
		public double xp;
		public double health;
		/** Seconds between kills for walking and waiting. */
		public double gap = 0.7;
	}

	public static final class Tier {
		public double health;
		/** Combat XP that summons the boss. */
		public double xp;
		public double coins;
		public int combat;
		public int level;
		public int reward;
		/** Seconds when the boss can't be hurt. */
		public double pause;
		/** Hits to break each of its three shields. */
		public double shieldHits;
		/** Share of damage that counts, for bosses that are only sometimes vulnerable. */
		public double damageShare = 1;
		/** Whether only the slayer's own daggers get through its shield. */
		public boolean attuned;
		/** Seconds before the quest fails, or 0 if unknown. */
		public double limit;
		/** An average miniboss. */
		public double miniXp;
		public double miniHealth;
	}

	public record Estimate(int tier, double perHour, double bossSeconds, double spawnSeconds, Mob mob, double damage, boolean tooSlow) {
		public double slayerXp(Slayer slayer) {
			return perHour * slayer.tiers.get(tier - 1).reward;
		}
	}

	/** Combat Wisdom most players have from slayer kills and boosters. */
	private static final double BASE_WISDOM = 20;
	/** Hits on one mob per second without Attack Speed, and the most that Attack Speed can add. */
	private static final double BASE_HITS = 2;
	private static final double MAX_ATTACK_SPEED = 100;
	/** Minibosses need this much of the bar since the last one, and then have a 1 in 5 chance per kill. */
	private static final double MINIBOSS_SHARE = 0.19;
	private static final double KILLS_PER_MINIBOSS = 5;
	private static final double RIFT_HITS = 3;

	static final List<String> DAMAGE_STATS = List.of("DAMAGE", "STRENGTH", "CRITICAL_DAMAGE", "CRITICAL_CHANCE", "MELEE_DAMAGE_PERCENT",
			"DAMAGE_PERCENT", "LEVEL_DAMAGE_PERCENT", "WEAPON_DAMAGE_PERCENT", "BOSS_DAMAGE_PERCENT", "SWIPE_DAMAGE_PERCENT", "CRIT_BONUS_PERCENT",
			"ATTACK_SPEED", "FEROCITY", "COMBAT_WISDOM", "ATTUNED");

	/** The highest tier the player's levels allow. Slayer levels only count once they are known. */
	int highestTier(Map<String, Integer> levels) {
		int best = 1;
		for (int i = 0; i < tiers.size(); i++) {
			if (unlocked(tiers.get(i), levels)) best = i + 1;
		}
		return best;
	}

	private boolean unlocked(Tier tier, Map<String, Integer> levels) {
		return levels.getOrDefault("COMBAT", 60) >= tier.combat && levels.getOrDefault(levelKey(), 9) >= tier.level;
	}

	String levelKey() {
		return "SLAYER_" + type.toUpperCase(Locale.ROOT);
	}

	/** The unlocked tier that gives the most Slayer XP an hour without running out of time. */
	int bestTier(Stats total, Map<String, Integer> levels, boolean rift) {
		int best = 1;
		double most = 0;
		for (int i = 1; i <= tiers.size(); i++) {
			Estimate estimate = estimate(total, i, rift);
			if (!unlocked(tiers.get(i - 1), levels) || estimate.tooSlow() || estimate.slayerXp(this) <= most) continue;
			best = i;
			most = estimate.slayerXp(this);
		}
		return best;
	}

	/** @param total every stat, with percentages already applied */
	Estimate estimate(Stats total, int number, boolean rift) {
		Tier tier = tiers.get(number - 1);
		double hits = rift ? RIFT_HITS
				// Hits only land on whole ticks and nobody clicks perfectly, so about half of Attack Speed is lost.
				: BASE_HITS * Math.sqrt(1 + Math.clamp(total.get("ATTACK_SPEED"), 0, MAX_ATTACK_SPEED) / 100);
		double hit = rift ? 1 + total.get("RIFT_DAMAGE") : hitDamage(total);
		double ferocity = rift ? 0 : (20 + total.get("FEROCITY")) / 100;

		double mobDamage = hit * hits * (1 + ferocity);
		double xpBoost = 1 + (BASE_WISDOM + total.get("COMBAT_WISDOM")) / 100;
		Mob best = null;
		double perXp = Double.MAX_VALUE;
		for (Mob mob : mobs) {
			// The first hit lands while walking past, so only mobs that survive it take longer.
			double seconds = (Math.max(0, mob.health / mobDamage - 1 / hits) + mob.gap) / (mob.xp * xpBoost);
			if (seconds >= perXp) continue;
			best = mob;
			perXp = seconds;
		}
		double spawn = tier.xp * perXp;
		double bossDamage = hit * (1 + total.get("BOSS_DAMAGE_PERCENT") / 100) * hits * (1 + ferocity / ferocityDivisor)
				* tier.damageShare * (tier.attuned && total.get("ATTUNED") <= 0 ? 0.01 : 1);
		if (tier.miniXp > 0) {
			double miniXp = tier.miniXp * xpBoost;
			double count = tier.xp / (MINIBOSS_SHARE * tier.xp + KILLS_PER_MINIBOSS * best.xp * xpBoost + miniXp);
			double withMinibosses = (tier.xp - count * miniXp) * perXp + count * (tier.miniHealth / bossDamage + 2);
			// Weak setups are better off ignoring them.
			spawn = Math.min(spawn, withMinibosses);
		}
		double shields = 3 * tier.shieldHits / (hits * (1 + ferocity));
		double boss = tier.health / bossDamage + tier.pause + shields;
		return new Estimate(number, 3600 / (spawn + boss + overhead), boss, spawn, best, bossDamage, tier.limit > 0 && boss > tier.limit);
	}

	/** Damage of one average hit, leaving out how often you hit. */
	static double hitDamage(Stats total) {
		double chance = Math.clamp(30 + total.get("CRITICAL_CHANCE"), 0, 100) / 100;
		double added = 100 + total.get("MELEE_DAMAGE_PERCENT") + total.get("DAMAGE_PERCENT") + total.get("LEVEL_DAMAGE_PERCENT");
		return (5 + total.get("DAMAGE")) * (1.5 + total.get("STRENGTH") / 100)
				* (1 + chance * Math.max(0, 50 + total.get("CRITICAL_DAMAGE")) / 100)
				* Math.max(added, 1) / 100
				* (1 + total.get("WEAPON_DAMAGE_PERCENT") / 100)
				* (1 + total.get("SWIPE_DAMAGE_PERCENT") / 100)
				* (1 + total.get("CRIT_BONUS_PERCENT") / 100);
	}
}
