package io.github.miningcomms.core;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Counts what the Fossil Excavator gives, and works out what it is worth. */
public class Excavation {
	public static final String SCRAP = "Suspicious Scrap";
	private static final String POWDER = "Glacite Powder";
	private static final String DUST = "Fossil Dust";
	/** 500 Fossil Dust can be turned into one scrap. */
	private static final double DUST_PER_SCRAP = 500;
	private static final long LOOT_MESSAGE_MILLIS = 3000;

	private static final Pattern AMOUNT_AFTER = Pattern.compile("(.+?) x([\\d,]+)");
	private static final Pattern AMOUNT_BEFORE = Pattern.compile("\\+?([\\d,]+)x? (.+)");

	/** Everything found this session, by item name. */
	public final Map<String, Long> loot = new LinkedHashMap<>();
	/** The same for the most recent dig. */
	public final Map<String, Long> last = new LinkedHashMap<>();
	public int digs;
	public int fossils;

	private final Map<String, Long> reading = new LinkedHashMap<>();
	private boolean inLoot;
	private long lootStarted;
	private long activeMillis;
	private long lastTick = -1;

	public void reset() {
		loot.clear();
		last.clear();
		digs = 0;
		fossils = 0;
		activeMillis = 0;
	}

	/** Only time spent at the excavator counts towards the hourly rates. */
	public void tick(long now, boolean here) {
		if (lastTick >= 0 && here) activeMillis += Math.clamp(now - lastTick, 0, 5000);
		lastTick = now;
	}

	public long activeMillis() {
		return activeMillis;
	}

	/** @return true when this message finished a dig */
	public boolean onChat(String raw, long now) {
		String line = Tracker.strip(raw);
		String text = line.strip();
		if (text.equals("You didn't find anything. Maybe next time!")) {
			reading.clear();
			finish();
			return true;
		}
		if (text.equals("EXCAVATION COMPLETE")) {
			reading.clear();
			inLoot = true;
			lootStarted = now;
			return false;
		}
		if (!inLoot) return false;
		if (now - lootStarted > LOOT_MESSAGE_MILLIS) {
			// The end of the list never came, so count what was read.
			finish();
			return true;
		}
		if (text.startsWith("▬▬▬")) {
			finish();
			return true;
		}
		// Loot is indented further than the headings around it.
		if (line.startsWith("    ") && !text.isEmpty()) read(text, reading);
		return false;
	}

	/** Adds one line of a loot list, such as "⸕ Flawed Amber Gemstone x2", to the items. */
	static void read(String text, Map<String, Long> items) {
		// Gemstones have a symbol in front of their name.
		String clean = text.replaceAll("^[^\\p{L}\\p{N}+]+", "").replaceAll("\\s+", " ");
		String name = clean;
		long amount = 1;
		Matcher after = AMOUNT_AFTER.matcher(clean);
		Matcher before = AMOUNT_BEFORE.matcher(clean);
		if (after.matches()) {
			name = after.group(1);
			amount = Tracker.number(after.group(2));
		} else if (before.matches()) {
			name = before.group(2);
			amount = Tracker.number(before.group(1));
		}
		name = name.replaceAll("^[^\\p{L}\\p{N}]+", "").strip();
		if (!name.isEmpty()) items.merge(name, amount, Long::sum);
	}

	private void finish() {
		inLoot = false;
		digs++;
		last.clear();
		last.putAll(reading);
		reading.forEach((name, amount) -> {
			loot.merge(name, amount, Long::sum);
			if (name.endsWith(" Fossil")) fossils += amount;
		});
		reading.clear();
	}

	public long powder() {
		return loot.getOrDefault(POWDER, 0L);
	}

	public static boolean isPowder(String name) {
		return name.equals(POWDER);
	}

	/** @return what a stack is worth in coins, or -1 if there is no price for it */
	public static double value(String name, long amount, Prices prices, boolean orders) {
		if (name.equals(DUST)) {
			double scrap = prices.buy(SCRAP, orders);
			return scrap < 0 ? -1 : scrap / DUST_PER_SCRAP * amount;
		}
		double each = prices.sell(name, orders);
		return each < 0 ? -1 : each * amount;
	}

	public static double value(Map<String, Long> items, Prices prices, boolean orders) {
		double total = 0;
		for (Map.Entry<String, Long> item : items.entrySet()) total += Math.max(0, value(item.getKey(), item.getValue(), prices, orders));
		return total;
	}

	/** Each dig uses up one scrap. */
	public static double cost(int digs, Prices prices, boolean orders) {
		return Math.max(0, prices.buy(SCRAP, orders)) * digs;
	}

	/** Hourly rate, or NaN until there is at least a minute of data. */
	public double perHour(double amount) {
		return activeMillis < 60_000 ? Double.NaN : amount * 3_600_000.0 / activeMillis;
	}
}
