package io.github.miningcomms.core;

import java.time.Instant;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns tab list lines and chat messages into statistics. Has no Minecraft code in it. */
public class Tracker {
	public enum Powder { MITHRIL, GEMSTONE, GLACITE }

	private static final ZoneId SERVER_ZONE = ZoneId.of("America/New_York");
	/** No ':' allowed in the name, so another player typing this in chat does not count. */
	private static final Pattern COMPLETE = Pattern.compile("([\\w' -]+?) Commission Complete! Visit the King to claim your rewards!");
	private static final Pattern CORPSE = Pattern.compile("(LAPIS|UMBER|TUNGSTEN|VANGUARD) CORPSE LOOT!");
	private static final Pattern HOTM_XP = Pattern.compile("\\+?([\\d,]+) (?:HOTM|HotM) (?:Experience|Exp|XP)");
	private static final Pattern AREA = Pattern.compile("Area: (.+)");
	private static final Pattern PROGRESS = Pattern.compile("(.+): (DONE|[\\d.]+%)");
	private static final Pattern POWDER = Pattern.compile("(?:᠅ ?)?(Mithril|Gemstone|Glacite)(?: Powder)?: ([\\d,]+)");
	private static final Pattern MINING_TOOL = Pattern.compile("\\b(?:COMMON|UNCOMMON|RARE|EPIC|LEGENDARY|MYTHIC|DIVINE|SPECIAL) (?:DUNGEON )?(?:PICKAXE|DRILL|GAUNTLET)\\b(?! [A-Z]{2})");
	/** Bigger jumps than this between two readings mean a profile change, not mining. */
	private static final long MAX_POWDER_JUMP = 1_000_000;

	public final Data data;

	public String island = "";
	/** True in the Glacite Tunnels part of the Dwarven Mines server. */
	public boolean inTunnels;
	/** The kind of mineshaft the player is in, or null. */
	public Shaft shaft;
	/** Commission name to progress, 0.0 to 1.0. */
	public final Map<String, Double> active = new LinkedHashMap<>();
	public boolean powderWidgetSeen;
	public boolean commissionWidgetSeen;
	public boolean doublePowder;

	public int commissions;
	public long commissionXp;
	public long corpseXp;
	public final Map<String, Integer> corpses = new LinkedHashMap<>();
	public final Map<Powder, Long> powderGained = new EnumMap<>(Powder.class);
	public boolean paused;

	private final Map<Powder, Long> lastPowder = new EnumMap<>(Powder.class);
	private final Map<String, Long> startedAt = new HashMap<>();
	private long activeMillis;
	private long lastTick = -1;
	private long lastMining = -1;
	private boolean inCorpseLoot;
	private long corpseLootStarted;

	public Tracker(Data data) {
		this.data = data;
	}

	public void resetSession() {
		commissions = 0;
		commissionXp = 0;
		corpseXp = 0;
		corpses.clear();
		powderGained.clear();
		startedAt.clear();
		activeMillis = 0;
	}

	/** Call when leaving a server or world, so stale readings are not compared with new ones. */
	public void onWorldChange() {
		island = "";
		inTunnels = false;
		shaft = null;
		lastPowder.clear();
		powderWidgetSeen = false;
		commissionWidgetSeen = false;
		doublePowder = false;
		inCorpseLoot = false;
	}

	public boolean inMineshaft() {
		return island.equals("Mineshaft") || island.equals("Glacite Mineshafts");
	}

	/** @return the corpse type if this message is the player looting one, such as "Lapis", or null */
	public static String lootedCorpse(String raw) {
		Matcher corpse = CORPSE.matcher(strip(raw).strip().replaceAll("\\s+", " "));
		return corpse.matches() ? titleCase(corpse.group(1)) : null;
	}

	public boolean inMines() {
		return island.equals("Dwarven Mines") || inMineshaft();
	}

	/** Whether an item's description says it is a pickaxe, drill or gauntlet. */
	public static boolean isMiningTool(List<String> lore) {
		return lore.stream().anyMatch(line -> MINING_TOOL.matcher(strip(line)).find());
	}

	public static boolean isFishingRod(List<String> lore) {
		return lore.stream().anyMatch(line -> strip(line).contains("FISHING ROD"));
	}

	/** On while mining, and for a while after so walking between commissions still counts. */
	public boolean isOn() {
		return inMines() && lastMining >= 0 && lastTick - lastMining <= data.offDelaySeconds * 1000L;
	}

	/** Advances the session clock. Only time while the tracker is on counts. */
	public void tick(long now, boolean holdingTool) {
		if (holdingTool && inMines()) lastMining = now;
		long elapsed = lastTick < 0 ? 0 : Math.clamp(now - lastTick, 0, 5000);
		lastTick = now;
		if (isOn() && !paused) activeMillis += elapsed;
	}

	public long activeMillis() {
		return activeMillis;
	}

	public void onTabList(List<String> lines) {
		String section = "";
		String newIsland = "";
		Map<String, Double> newActive = new LinkedHashMap<>();
		boolean sawCommissions = false;
		boolean sawPowder = false;
		boolean sawDouble = false;

		for (String raw : lines) {
			String line = strip(raw);
			if (line.isBlank()) continue;
			String text = line.strip();
			if (text.toLowerCase(Locale.ROOT).contains("2x powder")) sawDouble = true;

			if (!Character.isWhitespace(line.charAt(0))) {
				section = text;
				if (text.startsWith("Commissions")) sawCommissions = true;
				Matcher area = AREA.matcher(text);
				if (area.matches()) newIsland = area.group(1).strip();
				continue;
			}

			if (section.startsWith("Commissions")) {
				Matcher m = PROGRESS.matcher(text);
				if (m.matches()) newActive.put(m.group(1), parseProgress(m.group(2)));
			} else if (section.startsWith("Powders")) {
				Matcher m = POWDER.matcher(text);
				if (m.matches()) {
					sawPowder = true;
					onPowder(Powder.valueOf(m.group(1).toUpperCase(Locale.ROOT)), number(m.group(2)));
				}
			}
		}

		if (!newIsland.isEmpty()) island = newIsland;
		powderWidgetSeen = sawPowder;
		commissionWidgetSeen = sawCommissions;
		doublePowder = sawDouble;

		// Right after a server change the list is still loading, so keep what we knew.
		if (!sawCommissions) return;
		startedAt.keySet().retainAll(newActive.keySet());
		newActive.forEach((name, progress) -> {
			// Only time commissions we saw from (nearly) the start.
			Double before = active.get(name);
			// Progress without a pickaxe in hand, such as killing goblins, also counts as working.
			if (before != null && progress > before && inMines()) lastMining = lastTick;
			if (progress > 0 && progress < 1 && before != null && before == 0) startedAt.putIfAbsent(name, activeMillis);
		});
		active.clear();
		active.putAll(newActive);
	}

	private void onPowder(Powder type, long amount) {
		Long before = lastPowder.put(type, amount);
		if (before == null || paused) return;
		long gained = amount - before;
		// A drop means powder was spent, which is not a loss worth tracking.
		if (gained > 0 && gained <= MAX_POWDER_JUMP) powderGained.merge(type, gained, Long::sum);
	}

	/** @return the name of the commission this message completed, or null. */
	public String onChat(String raw, long now) {
		String text = strip(raw).strip().replaceAll("\\s+", " ");

		Matcher complete = COMPLETE.matcher(text);
		if (complete.matches()) {
			String name = titleCase(complete.group(1));
			onCommission(name, now);
			return name;
		}

		Matcher corpse = CORPSE.matcher(text);
		if (corpse.matches()) {
			corpses.merge(titleCase(corpse.group(1)), 1, Integer::sum);
			inCorpseLoot = true;
			corpseLootStarted = now;
			return null;
		}

		if (inCorpseLoot) {
			if (text.startsWith("▬▬▬") || now - corpseLootStarted > 3000) {
				inCorpseLoot = false;
			} else {
				Matcher xp = HOTM_XP.matcher(text);
				if (xp.matches()) {
					long amount = number(xp.group(1));
					corpseXp += amount;
					addXp(amount);
				}
			}
		}
		return null;
	}

	private void onCommission(String name, long now) {
		rollDay(now);
		int xp = xpFor(name);
		if (dailyBonusLeft(now) > 0 && data.hotmTier < 10) xp += Rewards.DAILY_BONUS_XP;

		commissions++;
		commissionXp += xp;
		data.dailyCount++;
		data.lifetimeCommissions++;
		addXp(xp);

		String key = name.toLowerCase(Locale.ROOT);
		for (String started : List.copyOf(startedAt.keySet())) {
			if (!started.toLowerCase(Locale.ROOT).equals(key)) continue;
			Data.Timing timing = data.timings.computeIfAbsent(key, k -> new Data.Timing());
			timing.count++;
			timing.totalMillis += activeMillis - startedAt.remove(started);
		}
	}

	private void addXp(long xp) {
		data.lifetimeXp += xp;
		if (data.goalXp > 0) data.goalXp = Math.max(0, data.goalXp - xp);
	}

	/** XP for one commission, without the daily bonus. */
	public int xpFor(String name) {
		Rewards.Area area = Rewards.areaOf(name, island);
		if (area == Rewards.Area.DWARVEN && data.dwarvenXp >= 0) return data.dwarvenXp;
		if (area == Rewards.Area.TUNNELS && data.tunnelXp >= 0) return data.tunnelXp;
		return Rewards.baseXp(area, data.hotmTier);
	}

	/** The daily bonus resets at midnight US Eastern time. */
	public void rollDay(long now) {
		String today = Instant.ofEpochMilli(now).atZone(SERVER_ZONE).toLocalDate().toString();
		if (!today.equals(data.dailyDate)) {
			data.dailyDate = today;
			data.dailyCount = 0;
		}
	}

	public int dailyBonusLeft(long now) {
		rollDay(now);
		return Math.max(0, Rewards.DAILY_BONUS_COUNT - data.dailyCount);
	}

	public long totalXp() {
		return commissionXp + corpseXp;
	}

	public double xpPerCommission() {
		return commissions == 0 ? 0 : (double) commissionXp / commissions;
	}

	/** Hourly rate, or -1 until there is at least a minute of data. */
	public double perHour(double amount) {
		return activeMillis < 60_000 ? -1 : amount * 3_600_000.0 / activeMillis;
	}

	public static String strip(String text) {
		return text.replaceAll("§.", "");
	}

	public static long number(String text) {
		try {
			return Long.parseLong(text.replace(",", ""));
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private static double parseProgress(String text) {
		if (text.equals("DONE")) return 1;
		try {
			// Keep in-progress commissions below 1 so only DONE counts as finished.
			return Math.min(0.999, Double.parseDouble(text.replace("%", "")) / 100);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	private static String titleCase(String text) {
		StringBuilder out = new StringBuilder();
		for (String word : text.strip().split(" ")) {
			if (word.isEmpty()) continue;
			if (!out.isEmpty()) out.append(' ');
			out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1).toLowerCase(Locale.ROOT));
		}
		return out.toString();
	}
}
