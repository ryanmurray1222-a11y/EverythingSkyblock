package io.github.miningcomms.core;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Keeps a separate loot and cost list for each way of making money. Items are read from the [Sacks] messages and from
 * the inventory (see {@link Pockets}), and corpse and Crystal Nucleus loot from chat. Loot seen in chat arrives in the sacks a little later, so it is
 * remembered as credit and taken off the next [Sacks] message instead of being counted again.
 *
 * <p>Compacting works the same way: the ore that leaves the sacks becomes credit for the enchanted items it turns into,
 * so ore counts once, when it is mined, however it is compacted afterwards.
 */
public class Profits {
	public enum Place {
		DWARVEN("DWARVEN PROFIT", "Commissions", "Per commission", false),
		/** The Glacite Tunnels and the mineshafts found in them. */
		TUNNELS("GLACITE PROFIT", "Mineshafts", "", true),
		NUCLEUS("NUCLEUS PROFIT", "Runs", "Per run", true),
		/** Mining with a pickaxe or drill in hand anywhere in the Crystal Hollows outside a Nucleus run. */
		GEMS("GEMSTONE PROFIT", "Pristine finds", "", false);

		public final String title;
		public final String counts;
		/** Empty where profit for each one would say nothing useful. */
		public final String each;
		public final boolean hasCosts;

		Place(String title, String counts, String each, boolean hasCosts) {
			this.title = title;
			this.counts = counts;
			this.each = each;
			this.hasCosts = hasCosts;
		}
	}

	public static class Ledger {
		public final Map<String, Long> loot = new LinkedHashMap<>();
		public final Map<String, Long> costs = new LinkedHashMap<>();
		public int count;
		private long activeMillis;

		public long activeMillis() {
			return activeMillis;
		}

		/** Hourly rate, or NaN until there is at least a minute of data. */
		public double perHour(double amount) {
			return activeMillis < 60_000 ? Double.NaN : amount * 3_600_000.0 / activeMillis;
		}
	}

	/** One looted corpse or finished Nucleus run. */
	public record Bundle(Place place, String name, Map<String, Long> loot, Map<String, Long> costs) {
	}

	/** Items that may turn up in the sacks without being income, counted in raw items. */
	private static final class Credit {
		final String id;
		final Compacting.Size size;
		long units;
		final long until;

		Credit(String name, long amount, long until) {
			this(name, amount * Compacting.of(name).units(), Compacting.of(name), until);
		}

		Credit(String name, long units, Compacting.Size size, long until) {
			this.id = Prices.idOf(name);
			this.size = size;
			this.units = units;
			this.until = until;
		}
	}

	/** A stretch of time in one mining area. */
	private static final class Span {
		/** The tracker that was running, or null if none was. */
		final Place place;
		/** With a pickaxe or drill in hand in the Crystal Hollows. */
		final boolean gems;
		final boolean fishing;
		final long start;
		long end;

		Span(Place place, boolean gems, boolean fishing, long start) {
			this.place = place;
			this.gems = gems;
			this.fishing = fishing;
			this.start = start;
			this.end = start;
		}

		long overlap(long from, long to) {
			return Math.min(to, end) - Math.max(from, start);
		}
	}

	private static final Pattern SACK_LINE = Pattern.compile("\\s*([+-][\\d,]+) (.+) \\((.+)\\)\\s*");
	private static final Pattern SACK_WINDOW = Pattern.compile("Last (\\d+)s");
	private static final Pattern PRISTINE = Pattern.compile("PRISTINE! You found .*Gemstone.*");
	private static final Pattern PART = Pattern.compile("\\[NPC] Professor Robot: Thanks for bringing me the (.+?)! Bring me .*");
	private static final Pattern BOUGHT = Pattern.compile("\\[Bazaar] (?:Bought|Claimed) ([\\d,]+)x (.+?) (?:for|worth) .*");
	private static final Set<String> PARTS = Set.of("Control Switch", "Electron Transmitter", "FTX 3070", "Robotron Reflector", "Superlite Motor", "Synthetic Heart");
	private static final Map<String, String> KEYS = Map.of("Umber", "Umber Key", "Tungsten", "Tungsten Key", "Vanguard", "Skeleton Key");
	/** Often forged or bought, which is not income. The ones that are found are read from chat. */
	private static final Set<String> SUPPLIES = Set.of("Umber Key", "Tungsten Key", "Skeleton Key", "Suspicious Scrap");
	private static final Pattern FROM_SACKS = Pattern.compile("Moved ([\\d,]+) (.+) from your Sacks to your inventory\\.");
	/** What these hold does not come from mining areas. */
	private static final Pattern OTHER_SACKS = Pattern.compile(".*(?:Agronomy|Husbandry|Foraging|Fishing|Dungeon|Nether|Rune).*");
	private static final long LOOT_MESSAGE_MILLIS = 3000;
	private static final long LOOT_CREDIT_MILLIS = 90_000;
	private static final long TAKEN_CREDIT_MILLIS = 5 * 60_000;
	/** How much longer taken ore is remembered for the enchanted items made from it, which are never mined directly. */
	private static final long CRAFTED_EXTRA_MILLIS = 55 * 60_000;
	private static final long MINED_RECENTLY_MILLIS = 60_000;
	/** At most this much searching before the first crystal counts as part of the run. */
	private static final long MAX_SEARCH_MILLIS = 15 * 60_000;

	private final Map<Place, Ledger> ledgers = new EnumMap<>(Place.class);
	private final Map<Place, Bundle> last = new EnumMap<>(Place.class);
	private final List<Credit> credits = new ArrayList<>();
	/** Items that went into the inventory from a menu, whose removal from the sacks is still to be reported. */
	private final List<Credit> moved = new ArrayList<>();
	private final List<Span> history = new ArrayList<>();
	/** False until the first [Sacks] message, which has to be turned on in SkyBlock's settings. */
	public boolean sacksSeen;
	public boolean paused;

	/** Where the player is. All of the Crystal Hollows is GEMS here. */
	private Place region;
	private boolean inNucleus;
	private boolean inShaft;
	private boolean on;
	private boolean fishing;
	private boolean running;
	private long searchMillis;
	private long lastGem = Long.MIN_VALUE / 2;
	private long lastTick = -1;

	private Place reading;
	private String readingName;
	private long readingSince;
	private final Map<String, Long> readingLoot = new LinkedHashMap<>();
	private boolean keySaved;
	private long crystalAt = Long.MIN_VALUE / 2;
	private final Map<String, Long> runCosts = new LinkedHashMap<>();
	private final Set<String> partsGiven = new HashSet<>();

	public Profits() {
		for (Place place : Place.values()) ledgers.put(place, new Ledger());
	}

	public Ledger ledger(Place place) {
		return ledgers.get(place);
	}

	public Bundle last(Place place) {
		return last.get(place);
	}

	public void reset() {
		for (Place place : Place.values()) ledgers.put(place, new Ledger());
		last.clear();
		runCosts.clear();
		searchMillis = 0;
	}

	/** @param region where the player is, with GEMS for all of the Crystal Hollows, or null
	 *  @param on whether the player is working there, rather than passing through. In the Crystal Hollows this means
	 *            holding a pickaxe or drill right now
	 *  @param searching whether the time may belong to a Nucleus run that has not found a crystal yet
	 *  @param fishing nothing counts while fishing */
	public void tick(long now, Place region, boolean inNucleus, boolean inShaft, boolean on, boolean searching, boolean fishing) {
		long elapsed = lastTick < 0 ? 0 : Math.clamp(now - lastTick, 0, 5000);
		lastTick = now;
		this.region = region;
		this.inNucleus = inNucleus;
		this.on = on && !fishing;
		this.fishing = fishing;
		if (inShaft && !this.inShaft && !paused) ledger(Place.TUNNELS).count++;
		this.inShaft = inShaft;

		if (region != null) {
			Place place = current(now);
			boolean gems = region == Place.GEMS && this.on;
			Span latest = history.isEmpty() ? null : history.getLast();
			if (latest == null || latest.place != place || latest.gems != gems || latest.fishing != fishing || now - latest.end > 5000) {
				if (latest != null && now - latest.end <= 5000) latest.end = now;
				history.add(new Span(place, gems, fishing, now));
			}
			history.getLast().end = now;
		}
		history.removeIf(span -> now - span.end > 180_000);

		if (paused || region == null || fishing) return;
		if (region != Place.GEMS) {
			if (on) ledger(region).activeMillis += elapsed;
		} else if (current(now) == Place.NUCLEUS && running) {
			ledger(Place.NUCLEUS).activeMillis += elapsed;
		} else if (minedRecently(now)) {
			if (on && !inNucleus) ledger(Place.GEMS).activeMillis += elapsed;
		} else if (searching) {
			// This may turn out to be the search for a run's first crystal.
			searchMillis = Math.min(MAX_SEARCH_MILLIS, searchMillis + elapsed);
		}
	}

	private boolean minedRecently(long now) {
		return now - lastGem < MINED_RECENTLY_MILLIS;
	}

	/** @return the one tracker that belongs to what the player is doing, or null */
	public Place current(long now) {
		if (fishing) return null;
		if (region != Place.GEMS) return region;
		if (inNucleus || running && !minedRecently(now)) return Place.NUCLEUS;
		return on ? Place.GEMS : null;
	}

	/** Like {@link #current}, but null while the player is not working. */
	public Place showing(long now) {
		return on || region == Place.GEMS ? current(now) : null;
	}

	public void onCommission() {
		if (!paused && region == Place.DWARVEN) ledger(region).count++;
	}

	/** Loot that another tracker already counted, so the sacks should not count it again. */
	public void alreadyCounted(Map<String, Long> loot, long now) {
		loot.forEach((name, amount) -> credit(name, amount, now + LOOT_CREDIT_MILLIS));
	}

	private void credit(String name, long amount, long until) {
		if (amount > 0) credits.add(new Credit(name, amount, until));
	}

	/** Items that arrived through a menu: taken from a sack or chest, crafted or bought. Never income. */
	void moved(String name, long amount, long now) {
		long left = afterCredit(name, amount, now) / Compacting.of(name).units();
		if (left > 0) moved.add(new Credit(name, left, now + LOOT_CREDIT_MILLIS));
	}

	/** Items that left the inventory, perhaps into a sack. */
	void putAway(String name, long amount, long now) {
		credit(name, amount, now + TAKEN_CREDIT_MILLIS);
	}

	/** Items that arrived in the inventory with no menu open. */
	void found(String name, long amount, Place place, long now) {
		add(name, afterCredit(name, amount, now), place);
	}

	private void add(String name, long units, Place place) {
		if (units <= 0 || place == null || paused || SUPPLIES.contains(name)) return;
		long size = Compacting.of(name).units();
		boolean whole = units % size == 0;
		ledger(place).loot.merge(whole ? name : Compacting.rawName(name), whole ? units / size : units, Long::sum);
	}

	/** @return the tracker an item found now belongs to, or null */
	Place placeFor(String name, long now) {
		return region == Place.GEMS && on && isMined(name) ? Place.GEMS : current(now);
	}

	/** Whether this only comes from mining in the Crystal Hollows, whatever else is going on. */
	private static boolean isMined(String name) {
		String base = Compacting.of(name).base();
		return base.endsWith("_GEM") || base.equals("HARD_STONE");
	}

	/** Uses up credit for the same item, then for what it is made of. @return how many raw items are really new */
	private long afterCredit(String name, long amount, long now) {
		String id = Prices.idOf(name);
		Compacting.Size size = Compacting.of(name);
		long units = amount * size.units();
		for (Credit credit : credits) {
			if (credit.id.equals(id) && now <= credit.until) units = use(credit, units);
		}
		long extra = id.endsWith("_GEM") ? 0 : CRAFTED_EXTRA_MILLIS;
		for (Credit credit : credits) {
			boolean ingredient = credit.size.base().equals(size.base()) && credit.size.units() < size.units();
			if (ingredient && now <= credit.until + extra) units = use(credit, units);
		}
		return units;
	}

	private static long use(Credit credit, long units) {
		long used = Math.min(units, credit.units);
		credit.units -= used;
		return units - used;
	}

	/** @param details the hover text that lists each item */
	public void onSacks(String message, String details, long now) {
		sacksSeen = true;
		moved.removeIf(credit -> credit.units <= 0 || now > credit.until);
		credits.removeIf(credit -> credit.units <= 0 || now > credit.until + CRAFTED_EXTRA_MILLIS);
		List<Matcher> lines = new ArrayList<>();
		for (String line : Tracker.strip(details).split("\n")) {
			Matcher m = SACK_LINE.matcher(line);
			if (m.matches()) lines.add(m);
		}
		// Taken out first: putting the same items back later is not income.
		for (Matcher line : lines) {
			if (line.group(1).startsWith("-")) taken(clean(line.group(2)), Tracker.number(line.group(1).substring(1)), now);
		}
		Matcher window = SACK_WINDOW.matcher(Tracker.strip(message));
		long from = now - (window.find() ? Tracker.number(window.group(1)) : 30) * 1000;
		Place place = mostlyIn(from, now);
		boolean gems = place != Place.DWARVEN && place != Place.TUNNELS && minedGems(from, now);
		// Compacted items first, so that they use the credit of the ore they are made of.
		lines.sort(Comparator.comparingLong((Matcher line) -> Compacting.of(clean(line.group(2))).units()).reversed());
		for (Matcher line : lines) {
			if (!line.group(1).startsWith("+")) continue;
			String name = clean(line.group(2));
			long units = afterCredit(name, Tracker.number(line.group(1).substring(1)), now);
			if (OTHER_SACKS.matcher(line.group(3)).matches()) continue;
			Place target = place;
			if (region == Place.GEMS && isMined(name)) target = gems ? Place.GEMS : null;
			if (units > 0 && target == Place.GEMS && name.endsWith(" Gemstone") && !paused) lastGem = now;
			add(name, units, target);
		}
	}

	/** Items that left the sacks. Unless they are in the inventory now, they were compacted or crafted. */
	private void taken(String name, long amount, long now) {
		Compacting.Size size = Compacting.of(name);
		long units = amount * size.units();
		for (Credit item : moved) {
			if (item.size.base().equals(size.base()) && item.size.units() >= size.units()) units = use(item, units);
		}
		if (units > 0) credits.add(new Credit(name, units, size, now + TAKEN_CREDIT_MILLIS));
	}

	private static String clean(String name) {
		return name.replaceAll("^[^\\p{L}\\p{N}]+", "").strip();
	}

	/** The message covers the last half minute, so use what most of it was spent on. Null if that was none of the trackers. */
	private Place mostlyIn(long from, long to) {
		Map<Place, Long> time = new HashMap<>();
		for (Span span : history) {
			long overlap = span.overlap(from, to);
			if (overlap >= 0) time.merge(span.place, overlap, Long::sum);
		}
		return time.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
	}

	/** Teleporting between veins takes the drill out of hand, so gemstones only need more mining than fishing. */
	private boolean minedGems(long from, long to) {
		long mining = 0;
		long fished = 0;
		for (Span span : history) {
			long overlap = Math.max(0, span.overlap(from, to));
			if (span.gems) mining += overlap;
			if (span.fishing) fished += overlap;
		}
		return mining > 0 && mining >= fished;
	}

	/** @return the corpse or run this message finished, or null */
	public Bundle onChat(String raw, long now) {
		String line = Tracker.strip(raw);
		String text = line.strip().replaceAll("\\s+", " ");
		Bundle done = null;
		// The end of the list never came, so count what was read.
		if (reading != null && now - readingSince > LOOT_MESSAGE_MILLIS) done = finish(now);

		String corpse = Tracker.lootedCorpse(raw);
		if (corpse != null) {
			start(Place.TUNNELS, corpse, now);
		} else if (text.startsWith("CRYSTAL NUCLEUS LOOT BUNDLE")) {
			start(Place.NUCLEUS, "Nucleus run", now);
		} else if (reading != null) {
			if (text.startsWith("▬▬▬")) return finish(now);
			// Loot is indented further than the headings around it.
			if (line.startsWith("    ") && !text.isEmpty()) Excavation.read(text, readingLoot);
		} else {
			other(text, now);
		}
		return done;
	}

	private void other(String text, long now) {
		if (text.equals("LUCKY! Your Resourceful perk saved your key from being consumed!")) {
			keySaved = true;
		} else if (PRISTINE.matcher(text).matches()) {
			if (region != Place.GEMS) return;
			lastGem = now;
			if (!paused) ledger(Place.GEMS).count++;
		} else if (text.equals("EXCAVATOR! You found a Suspicious Scrap!")) {
			if (region != null && !paused) ledger(region).loot.merge(Excavation.SCRAP, 1L, Long::sum);
		} else if (text.startsWith("✦ CRYSTAL FOUND")) {
			crystalAt = now;
			if (!running && !paused) ledger(Place.NUCLEUS).activeMillis += searchMillis;
			searchMillis = 0;
			running = true;
		} else if (text.equals("Amethyst Crystal") && now - crystalAt < 1000) {
			// The temple only gives its crystal after a key has been used on the door.
			spend("Jungle Key");
		} else if (text.startsWith("[NPC] Professor Robot: ")) {
			robot(text);
		} else if (text.startsWith("[NPC] King Yolkar: This egg will help me")) {
			spend("Goblin Egg");
		} else {
			Matcher out = FROM_SACKS.matcher(text);
			if (out.matches()) {
				// Once for the inventory, and once for the [Sacks] message that follows.
				credit(out.group(2), Tracker.number(out.group(1)), now + LOOT_CREDIT_MILLIS);
				moved.add(new Credit(out.group(2), Tracker.number(out.group(1)), now + LOOT_CREDIT_MILLIS));
				return;
			}
			Matcher bought = BOUGHT.matcher(text);
			if (bought.matches()) credit(bought.group(2), Tracker.number(bought.group(1)), now + TAKEN_CREDIT_MILLIS);
		}
	}

	private void robot(String text) {
		Matcher part = PART.matcher(text);
		if (part.matches()) {
			if (!PARTS.contains(part.group(1))) return;
			partsGiven.add(part.group(1));
			spend(part.group(1));
		} else if (text.contains("This will work just fine.")) {
			spend("Precursor Apparatus");
			partsGiven.clear();
		} else if (text.contains("You've brought me all of the components")) {
			// The last part is not named, but it is the one that was still missing.
			PARTS.stream().filter(name -> !partsGiven.contains(name)).sorted().findFirst().ifPresent(this::spend);
			partsGiven.clear();
		}
	}

	private void spend(String item) {
		if (paused) return;
		ledger(Place.NUCLEUS).costs.merge(item, 1L, Long::sum);
		runCosts.merge(item, 1L, Long::sum);
	}

	private void start(Place place, String name, long now) {
		reading = place;
		readingName = name;
		readingSince = now;
		readingLoot.clear();
	}

	private Bundle finish(long now) {
		Place place = reading;
		reading = null;
		// Powder and experience cannot be sold.
		readingLoot.keySet().removeIf(name -> name.endsWith("Powder") || name.endsWith("Experience") || name.endsWith("XP"));
		alreadyCounted(readingLoot, now);

		Map<String, Long> costs = new LinkedHashMap<>();
		if (place == Place.TUNNELS) {
			String key = KEYS.get(readingName);
			if (key != null && !keySaved) costs.put(key, 1L);
			keySaved = false;
		} else {
			costs.putAll(runCosts);
			runCosts.clear();
			running = false;
		}
		if (paused) return null;

		Ledger ledger = ledger(place);
		readingLoot.forEach((name, amount) -> ledger.loot.merge(name, amount, Long::sum));
		if (place == Place.TUNNELS) costs.forEach((name, amount) -> ledger.costs.merge(name, amount, Long::sum));
		else ledger.count++;
		Bundle bundle = new Bundle(place, readingName, Map.copyOf(readingLoot), costs);
		last.put(place, bundle);
		return bundle;
	}

	/** What the items cost to buy. */
	public static double cost(Map<String, Long> items, Prices prices, boolean orders) {
		double total = 0;
		for (Map.Entry<String, Long> item : items.entrySet()) total += Math.max(0, prices.buy(item.getKey(), orders)) * item.getValue();
		return total;
	}

	public static double profit(Map<String, Long> loot, Map<String, Long> costs, Prices prices, boolean orders) {
		return Excavation.value(loot, prices, orders) - cost(costs, prices, orders);
	}
}
