package io.github.miningcomms.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Works out what to do next, from the player's own numbers where there are any. */
public final class Advisor {
	/** Starting guess for commissions the player has not been timed on yet. */
	private static final long DEFAULT_MILLIS = 5 * 60_000;

	private Advisor() {
	}

	/** The active commission with the most reward for the least remaining time, or null. */
	public static String best(Tracker t) {
		return t.active.entrySet().stream()
				.filter(e -> e.getValue() < 1)
				.max(Comparator.comparingDouble(e -> score(t, e)))
				.map(Map.Entry::getKey).orElse(null);
	}

	private static double score(Tracker t, Map.Entry<String, Double> e) {
		Data.Timing timing = t.data.timings.get(e.getKey().toLowerCase(Locale.ROOT));
		long full = timing == null || timing.count == 0 ? DEFAULT_MILLIS : Math.max(10_000, timing.average());
		double remaining = Math.max(5_000, full * (1 - e.getValue()));
		// At tier 10 commissions give no HotM XP, so rank by powder instead.
		double reward = t.data.hotmTier >= 10
				? Rewards.powder(Rewards.areaOf(e.getKey(), t.island), 10) : t.xpFor(e.getKey());
		return reward / remaining;
	}

	/** Every tip that applies right now, most urgent first. Kept short so they all fit on the panel. */
	public static List<String> tips(Tracker t, long now) {
		List<String> tips = new ArrayList<>();
		int tier = t.data.hotmTier;
		boolean glacite = t.inTunnels || t.island.contains("Mineshaft");

		if (!t.commissionWidgetSeen && t.inMines()) tips.add("Turn on the Commissions widget: /widget");
		if (!t.powderWidgetSeen && t.inMines()) tips.add("Turn on the Powders widget: /widget");
		if (tier == 0) tips.add("Set your tier for correct XP: /comms hotm 7");

		long done = t.active.values().stream().filter(p -> p >= 1).count();
		if (done > 0) tips.add("Claim " + done + " finished commission" + (done > 1 ? "s" : "") + " to free the slot");
		if (t.doublePowder) tips.add("2x Powder is on: mine all you can");
		String best = best(t);
		if (best != null) tips.add("Best next: " + best);
		if (t.dailyBonusLeft(now) > 0) {
			tips.add(tier >= 10 ? "Daily bonus left: extra powder each" : "Daily bonus left: +900 XP each, do quick ones");
		}

		if (tier > 0 && tier < 7) {
			tips.add("HotM 7 unlocks the Tunnels: 750 XP each");
		} else if (tier >= 10) {
			tips.add("HotM 10: Tunnels pay 3,000 Glacite, Dwarven 1,000 Mithril");
		} else if (tier >= 7 && !glacite) {
			tips.add("Tunnels pay more: 750 XP + 1,500 Glacite each");
		}
		if (glacite) {
			tips.add(tier >= 10 ? "Umber/Tungsten corpses: 5-10k powder with a key"
					: "Umber/Tungsten corpses: 1,000 XP + 5-10k powder with a key");
			if (tier < 10) tips.add("Leave shafts by portal or Ascension Rope: +500 XP");
		}
		if (tier >= 5 && !t.active.isEmpty() && t.active.size() < 4) tips.add("Core of the Mountain 3 adds a commission slot");
		return tips;
	}
}
