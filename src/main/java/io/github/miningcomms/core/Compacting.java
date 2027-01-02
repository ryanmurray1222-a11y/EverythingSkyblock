package io.github.miningcomms.core;

import java.util.List;
import java.util.Map;

/** Knows how many raw items a compacted one is made of, such as 160 Mithril in an Enchanted Mithril. */
public final class Compacting {
	/** @param base the id of the raw item
	 *  @param units how many of it are in one of this item */
	public record Size(String base, long units) {
	}

	private static final List<String> GEM_TIERS = List.of("ROUGH", "FLAWED", "FINE", "FLAWLESS");
	private static final Map<String, Size> KNOWN = new java.util.concurrent.ConcurrentHashMap<>();
	/** Raw items whose id is not simply the enchanted one without "ENCHANTED_". */
	private static final Map<String, String> RAW = Map.ofEntries(raw("MITHRIL", "MITHRIL_ORE"), raw("TITANIUM", "TITANIUM_ORE"),
			raw("GOLD", "GOLD_INGOT"), raw("COPPER", "COPPER_INGOT"),
			raw("IRON", "IRON_INGOT"), raw("ENDSTONE", "ENDER_STONE"), raw("SULPHUR", "SULPHUR_ORE"), raw("LAPIS_LAZULI", "INK_SACK:4"),
			raw("MYCELIUM", "MYCEL"), raw("RED_SAND", "SAND:1"), raw("GLOWSTONE", "ENCHANTED_GLOWSTONE_DUST"));

	private static Map.Entry<String, String> raw(String enchanted, String id) {
		return Map.entry(enchanted, id);
	}

	private Compacting() {
	}

	public static Size of(String itemName) {
		return KNOWN.computeIfAbsent(Prices.idOf(itemName), Compacting::work);
	}

	private static Size work(String id) {
		if (id.endsWith("_GEM")) {
			int split = id.indexOf('_');
			int tier = GEM_TIERS.indexOf(id.substring(0, split));
			return tier < 0 ? new Size(id, 1) : new Size("ROUGH" + id.substring(split), Math.round(Math.pow(80, tier)));
		}
		if (id.equals("CONCENTRATED_STONE")) return new Size("HARD_STONE", 576 * 576);
		if (id.equals("ENCHANTED_HARD_STONE")) return new Size("HARD_STONE", 576);
		if (id.equals("PACKED_ICE")) return new Size("ICE", 9);
		if (id.equals("ENCHANTED_PACKED_ICE")) return new Size("ICE", 160 * 160);
		if (id.equals("ENCHANTED_SNOW_BLOCK")) return new Size("SNOW_BLOCK", 160);
		if (!id.startsWith("ENCHANTED_")) return new Size(id, 1);
		// Enchanted blocks are made of enchanted items, which are made of raw ones.
		String from = id.endsWith("_BLOCK") ? id.substring(0, id.length() - 6) : id.endsWith("_CUBE") ? id.substring(0, id.length() - 5)
				: RAW.getOrDefault(id.substring(10), id.substring(10));
		Size inner = work(from);
		return new Size(inner.base, inner.units * 160);
	}

	/** The name of the raw item, such as "Mithril" for "Enchanted Mithril Block". */
	public static String rawName(String itemName) {
		if (Prices.idOf(itemName).endsWith("_GEM")) return itemName.replaceFirst("^\\w+", "Rough");
		if (itemName.equals("Concentrated Stone")) return "Hard Stone";
		String name = itemName.replaceFirst("^Enchanted ", "");
		if (name.equals("Packed Ice")) return "Ice";
		if (!name.equals("Snow Block")) name = name.replaceFirst(" (Block|Cube)$", "");
		// Blocks are named after the metal alone.
		return name.equals("Gold") || name.equals("Iron") || name.equals("Copper") ? name + " Ingot" : name.equals("Quartz") ? "Nether Quartz"
				: name.equals("Redstone") ? "Redstone Dust" : name.equals("Glowstone") ? "Glowstone Dust" : name;
	}
}
