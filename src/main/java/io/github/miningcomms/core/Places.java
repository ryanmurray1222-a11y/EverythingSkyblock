package io.github.miningcomms.core;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import io.github.miningcomms.core.Routes.Point;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The NPCs, ores and islands of SkyBlock, and what the player means when they type one. */
public class Places {
	/** @param resource true for ores, crops and mobs, which are areas to work in rather than one exact block */
	public record Spot(String name, String island, Point at, boolean resource) {
	}

	/** Field names match islands.json. */
	public static class Island {
		String id;
		String[] names;
		String title;
		String warp;

		public String id() {
			return id;
		}

		public String title() {
			return title;
		}

		/** The command to get there, or empty if there is none we know of. */
		public String warp() {
			return warp;
		}
	}

	/** Exactly one name was meant (possibly with several spots), or several could have been. */
	public record Match(List<Spot> spots, List<String> unsure) {
	}

	private static final String NUMBER = "(-?\\d{1,7}(?:\\.\\d+)?)";
	private static final Pattern COORDINATES = Pattern.compile(NUMBER + "[,\\s]+" + NUMBER + "(?:[,\\s]+" + NUMBER + ")?");

	private final List<Spot> spots = new ArrayList<>();
	private final Island[] islands;

	public Places(Reader spotJson, Reader islandJson) {
		Gson gson = new Gson();
		islands = gson.fromJson(islandJson, Island[].class);
		for (var entry : gson.fromJson(spotJson, JsonArray.class)) {
			JsonArray row = entry.getAsJsonArray();
			JsonArray at = row.get(2).getAsJsonArray();
			// The middle of the block.
			spots.add(new Spot(row.get(0).getAsString(), row.get(1).getAsString(), new Point(Math.floor(at.get(0).getAsDouble()) + 0.5,
					at.get(1).getAsDouble(), Math.floor(at.get(2).getAsDouble()) + 0.5), row.size() > 3));
		}
	}

	public List<Spot> spots() {
		return spots;
	}

	/** @return the island for a name from the tab list, or null if there is no map of it */
	public Island islandNamed(String tabName) {
		String wanted = simple(tabName);
		for (Island island : islands) {
			for (String name : island.names) {
				if (simple(name).equals(wanted)) return island;
			}
		}
		return null;
	}

	public Island island(String id) {
		for (Island island : islands) {
			if (island.id.equals(id)) return island;
		}
		return null;
	}

	/** @param here id of the island the player is on, which wins when a short name fits several NPCs */
	public Match find(String typed, String here) {
		String wanted = simple(typed);
		if (wanted.isEmpty()) return new Match(List.of(), List.of());
		List<Spot> found = matching(name -> name.equals(wanted));
		// "onyx gemstones", "umber vein" and "coal ore" all just mean the material.
		String material = wanted.replaceAll("( (gemstones?|gems?|veins?|ores?|blocks?|collector|miner))+$", "");
		if (found.isEmpty()) found = matching(name -> name.equals(material)).stream().filter(Spot::resource).toList();
		if (found.isEmpty()) found = matching(name -> name.startsWith(wanted));
		if (found.isEmpty()) found = matching(name -> name.contains(wanted));
		if (found.isEmpty() && wanted.length() >= 4) found = matching(name -> typos(name, wanted) <= (wanted.length() < 7 ? 1 : 2));

		TreeSet<String> names = names(found);
		if (names.size() > 1) {
			List<Spot> near = found.stream().filter(spot -> spot.island.equals(here)).toList();
			TreeSet<String> nearNames = names(near);
			if (nearNames.size() != 1) return new Match(List.of(), List.copyOf(names));
			String only = nearNames.first();
			found = found.stream().filter(spot -> spot.name.equalsIgnoreCase(only)).toList();
		}
		return new Match(found, List.of());
	}

	/** Names to offer while typing: everything that fits, or just this island's NPCs before anything is typed. */
	public List<String> suggest(String typed, String here) {
		String wanted = simple(typed);
		TreeSet<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		for (Spot spot : spots) {
			if (wanted.isEmpty() ? spot.island.equals(here) : simple(spot.name).contains(wanted)) names.add(spot.name);
		}
		return List.copyOf(names);
	}

	/** Reads "10 70 -20", "10, 70, -20", "x: 10 y: 70 z: -20" or just "10 -20". A missing height is NaN. */
	public static Point coordinates(String typed) {
		Matcher m = COORDINATES.matcher(typed.replaceAll("(?i)[xyz]\\s*[:=]?", " ").replaceAll("[()\\[\\]]", " ").strip());
		if (!m.matches()) return null;
		boolean full = m.group(3) != null;
		return new Point(middle(m.group(1)), full ? Double.parseDouble(m.group(2)) : Double.NaN, middle(m.group(full ? 3 : 2)));
	}

	private static double middle(String number) {
		double value = Double.parseDouble(number);
		return number.contains(".") ? value : value + 0.5;
	}

	private List<Spot> matching(Predicate<String> test) {
		return spots.stream().filter(spot -> test.test(simple(spot.name))).toList();
	}

	private static TreeSet<String> names(List<Spot> list) {
		TreeSet<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		for (Spot spot : list) names.add(spot.name);
		return names;
	}

	/** Ignores capitals, apostrophes and other punctuation. */
	private static String simple(String text) {
		return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N} ]", "").replaceAll("\\s+", " ").strip();
	}

	private static int typos(String a, String b) {
		int[] row = new int[b.length() + 1];
		for (int j = 0; j <= b.length(); j++) row[j] = j;
		for (int i = 1; i <= a.length(); i++) {
			int diagonal = row[0];
			row[0] = i;
			for (int j = 1; j <= b.length(); j++) {
				int above = row[j];
				row[j] = Math.min(Math.min(row[j] + 1, row[j - 1] + 1), diagonal + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
				diagonal = above;
			}
		}
		return row[b.length()];
	}
}
