package dev.skyupgrade.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Understands the SkyBlock menus the mod reads from. */
public final class MenuReader {
	public static final String PETS = "Pets";
	public static final String ACCESSORIES = "Accessory Bag";
	private static final Pattern ATTRIBUTE = Pattern.compile("^(.+?)(?: ([IVX]+|\\d+))?$");

	/** Menus worth opening once, by the name to show the player. */
	private static final Map<String, Pattern> MAIN_MENUS = new LinkedHashMap<>();

	static {
		// The wardrobe was split into armor sets and equipment sets when SkyBlock added loadouts.
		MAIN_MENUS.put("Armor Sets", Pattern.compile("Armor Sets|Wardrobe.*"));
		MAIN_MENUS.put("Equipment Sets", Pattern.compile("Equipment Sets|Equipment Wardrobe.*|Your Equipment.*"));
		MAIN_MENUS.put(PETS, Pattern.compile("Pets\\b.*"));
		MAIN_MENUS.put(ACCESSORIES, Pattern.compile("Accessory Bag"));
		MAIN_MENUS.put("Ender Chest", Pattern.compile("Ender Chest.*"));
		MAIN_MENUS.put("Backpacks", Pattern.compile(".*Backpack.*\\(.*\\)"));
	}

	/** Other menus that show the player's own things. Shops, auctions and other people's profiles must not match. */
	private static final Pattern OTHER_STORAGE = Pattern.compile("Personal Vault|Fishing Bag|(\\w+ )?Toolkit");
	private static final Pattern SKILL = Pattern.compile("^([A-Z][a-z]+) (\\d+|[IVXLC]+)$");
	private static final Pattern HOTM_TIER = Pattern.compile("^Tier (\\d+|[IVXLC]+)$");
	private static final Pattern CATACOMBS = Pattern.compile("^(?:The )?Catacombs (?:Mastery )?(\\d+|[IVXLC]+)\\W*$");
	private static final Pattern BANK_MENU = Pattern.compile("(?:Personal |Co-op )?Bank\\b.*");
	private static final Pattern SLAYER_LEVEL = Pattern.compile("(Zombie|Spider|Wolf|Enderman|Blaze|Vampire) Slayer:? (?:LVL |Level )?(\\d+|[IVX]+)\\b");
	private static final Pattern BALANCE = Pattern.compile("Current balance: ([\\d,]+)");
	private static final List<String> SKILLS = List.of("FARMING", "MINING", "COMBAT", "FORAGING", "FISHING",
			"ENCHANTING", "ALCHEMY", "TAMING", "CARPENTRY", "HUNTING", "RUNECRAFTING", "SOCIAL");

	private MenuReader() {
	}

	/** Removes colors, icons and a leading page number, so "(1/3) Armor Sets" becomes "Armor Sets". */
	static String cleanTitle(String title) {
		return GameData.stripColors(title).replaceAll("[\\uE000-\\uF8FF]", "").trim().replaceFirst("^\\(\\d+/\\d+\\)\\s*", "");
	}

	public static boolean isStorage(String title) {
		String clean = cleanTitle(title);
		return OTHER_STORAGE.matcher(clean).matches()
				|| MAIN_MENUS.values().stream().anyMatch(pattern -> pattern.matcher(clean).matches());
	}

	/** The main menus that haven't been read yet, given the titles that have. */
	public static List<String> unread(Collection<String> titles, Map<String, Integer> levels, Map<String, Integer> attributes) {
		List<String> missing = new ArrayList<>();
		MAIN_MENUS.forEach((name, pattern) -> {
			if (titles.stream().noneMatch(title -> pattern.matcher(cleanTitle(title)).matches())) missing.add(name);
		});
		if (attributes.isEmpty()) missing.add("Attribute Menu");
		if (!levels.containsKey("MINING")) missing.add("Your Skills");
		if (!levels.containsKey("HOTM")) missing.add("Heart of the Mountain");
		if (!levels.containsKey("CATACOMBS")) missing.add("Dungeoneering (in Your Skills)");
		return missing;
	}

	public static boolean isAttributes(String title) {
		return cleanTitle(title).equals("Attribute Menu");
	}

	/** Whether any page of a main menu has been read. */
	public static boolean hasRead(String menu, Collection<String> titles) {
		return titles.stream().anyMatch(title -> MAIN_MENUS.get(menu).matcher(cleanTitle(title)).matches());
	}

	/** Saves an attribute's level from its icon, such as "Fortunate Miner VII". No numeral means level 0. */
	public static void readAttribute(String itemName, Map<String, Integer> attributes) {
		Matcher match = ATTRIBUTE.matcher(GameData.stripColors(itemName));
		if (match.matches()) attributes.put(match.group(1), match.group(2) == null ? 0 : Math.min(number(match.group(2)), 10));
	}

	/** Reads a pet's data, which is JSON text on some items and a tag on others. Returns null if it isn't a pet. */
	public static OwnedItem.PetInfo readPet(String data) {
		OwnedItem.PetInfo pet = new OwnedItem.PetInfo();
		pet.type = petField(data, "type");
		pet.rarity = petField(data, "tier");
		pet.heldItem = petField(data, "heldItem");
		try {
			pet.exp = Double.parseDouble(petField(data, "exp"));
		} catch (NumberFormatException e) {
			pet.exp = 0;
		}
		return pet.type.isEmpty() || pet.rarity.isEmpty() ? null : pet;
	}

	private static String petField(String data, String name) {
		Matcher match = Pattern.compile("[{,]\\s*\"?" + name + "\"?\\s*:\\s*\"?([^\",}]+)").matcher(data);
		return match.find() ? match.group(1).trim() : "";
	}

	public static boolean isLevels(String title) {
		String clean = cleanTitle(title);
		return clean.equals("Your Skills") || clean.equals("Heart of the Mountain") || isCatacombs(clean)
				|| clean.equals("Slayer") || BANK_MENU.matcher(clean).matches();
	}

	private static boolean isCatacombs(String cleanTitle) {
		return cleanTitle.equals("Dungeoneering") || cleanTitle.startsWith("Catacombs Mastery");
	}

	/** Reads one menu icon and saves the level it shows, if any. */
	public static void readLevel(String menuTitle, String itemName, String lore, Map<String, Integer> levels) {
		String title = cleanTitle(menuTitle);
		String name = GameData.stripColors(itemName);
		if (title.equals("Your Skills")) {
			Matcher match = SKILL.matcher(name);
			if (match.matches()) {
				String skill = match.group(1).toUpperCase(Locale.ROOT);
				if (SKILLS.contains(skill)) levels.put(skill, number(match.group(2)));
				if (skill.equals("DUNGEONEERING")) levels.put("CATACOMBS", number(match.group(2)));
			} else if (SKILLS.contains(name.toUpperCase(Locale.ROOT))) {
				levels.put(name.toUpperCase(Locale.ROOT), 0);
			}
		} else if (title.equals("Heart of the Mountain")) {
			Matcher match = HOTM_TIER.matcher(name);
			if (match.matches() && GameData.stripColors(lore).contains("UNLOCKED")) {
				levels.merge("HOTM", number(match.group(1)), Math::max);
			}
		} else if (isCatacombs(title)) {
			Matcher match = CATACOMBS.matcher(name);
			// One icon per level, and only the unlocked ones count.
			boolean reached = !name.contains("Mastery") || GameData.stripColors(lore).contains("UNLOCKED");
			if (match.matches() && reached) levels.merge("CATACOMBS", number(match.group(1)), Math::max);
		} else if (title.equals("Slayer")) {
			Matcher match = SLAYER_LEVEL.matcher(name + "\n" + GameData.stripColors(lore));
			if (match.find()) levels.put("SLAYER_" + match.group(1).toUpperCase(Locale.ROOT), number(match.group(2)));
		} else if (BANK_MENU.matcher(title).matches()) {
			Matcher match = BALANCE.matcher(GameData.stripColors(lore));
			// Only whole millions matter, since that's what the Golden Dragon counts.
			if (match.find()) levels.put("BANK", (int) Math.min(Long.parseLong(match.group(1).replace(",", "")) / 1_000_000, 1_000_000));
		}
	}

	static int number(String text) {
		if (Character.isDigit(text.charAt(0))) return Integer.parseInt(text);
		int total = 0;
		int previous = 0;
		for (int i = text.length() - 1; i >= 0; i--) {
			int value = switch (text.charAt(i)) {
				case 'I' -> 1;
				case 'V' -> 5;
				case 'X' -> 10;
				case 'L' -> 50;
				default -> 100;
			};
			total += value < previous ? -value : value;
			previous = value;
		}
		return total;
	}
}
