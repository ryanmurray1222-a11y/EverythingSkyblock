package io.github.miningcomms.core;

import java.util.Locale;
import java.util.Set;

/** Base commission rewards by area. Numbers are from the community wiki, December 2026. */
public final class Rewards {
	public enum Area { DWARVEN, TUNNELS, OTHER }

	public static final int DAILY_BONUS_XP = 900;
	public static final int DAILY_BONUS_COUNT = 4;

	private static final Set<String> TUNNEL_COMMISSIONS = Set.of(
			"aquamarine gemstone collector", "citrine gemstone collector", "onyx gemstone collector",
			"peridot gemstone collector", "glacite collector", "umber collector", "tungsten collector",
			"aquamarine collector", "citrine collector", "onyx collector", "peridot collector",
			"mineshaft explorer", "corpse looter", "scrap collector", "maniac slayer");

	private Rewards() {
	}

	public static Area areaOf(String commission, String island) {
		if (island.equals("Crystal Hollows")) return Area.OTHER;
		return TUNNEL_COMMISSIONS.contains(commission.toLowerCase(Locale.ROOT)) ? Area.TUNNELS : Area.DWARVEN;
	}

	/** Base HotM XP. Tier 0 means the player has not told us their tier. */
	public static int baseXp(Area area, int tier) {
		if (tier >= 10) return 0;
		return switch (area) {
			case TUNNELS -> 750;
			case OTHER -> 400;
			case DWARVEN -> tier == 1 ? 100 : tier == 2 ? 200 : 400;
		};
	}

	public static int powder(Area area, int tier) {
		int base = switch (area) {
			case TUNNELS -> 1500;
			case DWARVEN -> 500;
			case OTHER -> 0;
		};
		return tier >= 10 ? base * 2 : base;
	}
}
