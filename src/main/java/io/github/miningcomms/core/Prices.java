package io.github.miningcomms.core;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.Reader;
import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bazaar prices by item id, and how to find the id for a name in chat. */
public class Prices {
	/** @param bid the best buy order, which is what selling instantly pays
	 *  @param ask the cheapest sell offer, which is what buying instantly costs */
	public record Quote(double bid, double ask) {
	}

	/** Taken from everything sold on the Bazaar. */
	private static final double TAX = 0.0125;
	private static final Pattern ESSENCE = Pattern.compile("(.+) Essence");
	private static final Pattern GEMSTONE = Pattern.compile("(Rough|Flawed|Fine|Flawless|Perfect) (.+?)(?: Gemstone)?");
	private static final Pattern BOOK = Pattern.compile("(?:Enchanted Book \\()?(.+?) ([IVX]+)\\)?(?: Book)?");
	private static final Map<String, Integer> ROMAN = Map.of("I", 1, "II", 2, "III", 3, "IV", 4, "V", 5, "VI", 6, "VII", 7, "VIII", 8, "IX", 9, "X", 10);

	/** Items whose id does not follow from their name. */
	private static final Map<String, String> ODD_IDS = Map.ofEntries(Map.entry("Mithril", "MITHRIL_ORE"), Map.entry("Titanium", "TITANIUM_ORE"),
			Map.entry("Sulphur", "SULPHUR_ORE"), Map.entry("End Stone", "ENDER_STONE"), Map.entry("Enchanted End Stone", "ENCHANTED_ENDSTONE"),
			Map.entry("Redstone Dust", "REDSTONE"), Map.entry("Enchanted Redstone Dust", "ENCHANTED_REDSTONE"), Map.entry("Lapis Lazuli", "INK_SACK:4"),
			Map.entry("Enchanted Gold Ingot", "ENCHANTED_GOLD"), Map.entry("Enchanted Iron Ingot", "ENCHANTED_IRON"),
			Map.entry("Nether Quartz", "QUARTZ"), Map.entry("Enchanted Nether Quartz", "ENCHANTED_QUARTZ"),
			Map.entry("Mycelium", "MYCEL"), Map.entry("Red Sand", "SAND:1"),
			Map.entry("Blue Goblin Egg", "GOBLIN_EGG_BLUE"), Map.entry("Green Goblin Egg", "GOBLIN_EGG_GREEN"),
			Map.entry("Red Goblin Egg", "GOBLIN_EGG_RED"), Map.entry("Yellow Goblin Egg", "GOBLIN_EGG_YELLOW"),
			Map.entry("Divan's Alloy", "DIVAN_ALLOY"), Map.entry("Brass Dye", "DYE_COPPER"), Map.entry("Pickonimbus 2000", "PICKONIMBUS"), Map.entry("Shattered Locket", "SHATTERED_PENDANT"));
	private static final Map<String, String> KNOWN = new ConcurrentHashMap<>(ODD_IDS);

	private final Map<String, Quote> quotes;
	/** Lowest buy-it-now price of things that are not on the Bazaar. */
	private final Map<String, Double> auctions;
	/** Ids that were asked about but are not on the Bazaar. */
	private final Set<String> notOnBazaar = ConcurrentHashMap.newKeySet();

	public Prices(Map<String, Quote> quotes) {
		this(quotes, Map.of());
	}

	private Prices(Map<String, Quote> quotes, Map<String, Double> auctions) {
		this.quotes = quotes;
		this.auctions = auctions;
	}

	public Prices withAuctions(Map<String, Double> lowest) {
		return new Prices(quotes, lowest);
	}

	/** Remembers the real id of an item the player has held. */
	public static void learn(String name, String id) {
		if (!ODD_IDS.containsKey(name)) KNOWN.put(name, id);
	}

	public boolean isEmpty() {
		return quotes.isEmpty();
	}

	/** @return coins for selling one on the Bazaar after tax, otherwise its auction price, or -1 if neither is known */
	public double sell(String itemName, boolean orders) {
		Quote q = quotes.get(idOf(itemName));
		if (q == null) return auction(itemName);
		double price = orders ? q.ask : q.bid;
		return price <= 0 ? -1 : price * (1 - TAX);
	}

	/** @return coins for buying one, or -1 if there is no price */
	public double buy(String itemName, boolean orders) {
		Quote q = quotes.get(idOf(itemName));
		if (q == null) return auction(itemName);
		double price = orders ? q.bid : q.ask;
		return price <= 0 ? -1 : price;
	}

	private double auction(String itemName) {
		String id = idOf(itemName);
		if (!quotes.isEmpty()) notOnBazaar.add(id);
		double price = auctions.getOrDefault(id, -1.0);
		return price > 0 ? price : -1;
	}

	/** Ids that need an auction price, because the Bazaar has none. */
	public Set<String> notOnBazaar() {
		return notOnBazaar;
	}

	/** @return whether one of these items is valued at its auction price */
	public boolean usesAuctions(Collection<String> itemNames) {
		return itemNames.stream().anyMatch(name -> !quotes.containsKey(idOf(name)) && auctions.getOrDefault(idOf(name), -1.0) > 0);
	}

	/** Reads SkyCofl's answer about one item. @return the lowest price, or 0 if nobody is selling it */
	public static double readLowest(Reader in) throws IOException {
		double lowest = 0;
		JsonReader json = new JsonReader(in);
		json.beginObject();
		while (json.hasNext()) {
			if (json.nextName().equals("lowest") && json.peek() == JsonToken.NUMBER) lowest = json.nextDouble();
			else json.skipValue();
		}
		json.endObject();
		return lowest;
	}

	public static String idOf(String name) {
		return KNOWN.computeIfAbsent(name, Prices::work);
	}

	private static String work(String name) {
		Matcher essence = ESSENCE.matcher(name);
		if (essence.matches()) return "ESSENCE_" + id(essence.group(1));
		if (name.endsWith(" Dye")) return "DYE_" + id(name.substring(0, name.length() - 4));
		Matcher gem = GEMSTONE.matcher(name);
		if (gem.matches()) return id(gem.group(1)) + "_" + id(gem.group(2)) + "_GEM";
		Matcher book = BOOK.matcher(name);
		if (book.matches() && ROMAN.containsKey(book.group(2))) return "ENCHANTMENT_" + id(book.group(1)) + "_" + ROMAN.get(book.group(2));
		return id(name);
	}

	private static String id(String name) {
		return name.toUpperCase(Locale.ROOT).replaceAll("['’]", "").replaceAll("[^A-Z0-9]+", "_");
	}

	/** Reads Hypixel's Bazaar answer piece by piece, because it is several megabytes long. */
	public static Prices read(Reader in) throws IOException {
		Map<String, Quote> out = new HashMap<>();
		JsonReader json = new JsonReader(in);
		json.beginObject();
		while (json.hasNext()) {
			if (!json.nextName().equals("products")) {
				json.skipValue();
				continue;
			}
			json.beginObject();
			while (json.hasNext()) {
				String id = json.nextName();
				double bid = 0;
				double ask = 0;
				json.beginObject();
				while (json.hasNext()) {
					// Named from the other side: sell_summary holds the orders a seller can sell to.
					switch (json.nextName()) {
						case "sell_summary" -> bid = best(json, true);
						case "buy_summary" -> ask = best(json, false);
						default -> json.skipValue();
					}
				}
				json.endObject();
				out.put(id, new Quote(bid, ask));
			}
			json.endObject();
		}
		json.endObject();
		return new Prices(out);
	}

	private static double best(JsonReader json, boolean highest) throws IOException {
		double best = 0;
		json.beginArray();
		while (json.hasNext()) {
			json.beginObject();
			while (json.hasNext()) {
				if (!json.nextName().equals("pricePerUnit")) {
					json.skipValue();
					continue;
				}
				double price = json.nextDouble();
				if (best == 0 || (highest ? price > best : price < best)) best = price;
			}
			json.endObject();
		}
		json.endArray();
		return best;
	}
}
