package dev.skyupgrade.core;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** An item the player owns, as read from its SkyBlock data. Saved to disk with Gson. */
public final class OwnedItem {
	public String id = "";
	public String uuid = "";
	public String name = "";
	public String reforge = "";
	public boolean recombobulated;
	public int hotPotatoBooks;
	public Map<String, Integer> enchants = new HashMap<>();
	/** Part slot ("engine", "line") to upper-case item id. */
	public Map<String, String> parts = new HashMap<>();
	/** Gem slot ("JADE_0") to "QUALITY:GEM", such as "FLAWLESS:JADE". */
	public Map<String, String> gems = new HashMap<>();
	public Set<String> unlockedGemSlots = new HashSet<>();

	/** Upgrade stars, including master stars. Null if it was saved before the mod read them. */
	public Integer stars;
	/** Whether a normal item was converted into a dungeon item. */
	public boolean dungeonized;

	/** Filled in when the item is a pet. */
	public PetInfo pet;

	public static final class PetInfo {
		public String type = "";
		public String rarity = "";
		public double exp;
		public String heldItem = "";
	}

	/** Falls back to the stars in the name, which can't tell 5 stars from 10. */
	int knownStars() {
		if (stars != null) return stars;
		int count = 0;
		for (char symbol : name.toCharArray()) {
			if (symbol == '\u272A') count++;
			// Master stars are one symbol from 1 to 5.
			if (symbol >= '\u278A' && symbol <= '\u278E') count += symbol - '\u278A' + 1;
		}
		return count;
	}

	OwnedItem copy() {
		OwnedItem copy = new OwnedItem();
		copy.id = id;
		copy.uuid = uuid;
		copy.name = name;
		copy.reforge = reforge;
		copy.recombobulated = recombobulated;
		copy.hotPotatoBooks = hotPotatoBooks;
		copy.enchants = enchants;
		copy.parts = parts;
		copy.gems = gems;
		copy.unlockedGemSlots = unlockedGemSlots;
		copy.stars = stars;
		copy.dungeonized = dungeonized;
		copy.pet = pet;
		return copy;
	}

	public String key() {
		if (pet != null && uuid.isEmpty()) return pet.type + pet.rarity + pet.exp;
		return uuid.isEmpty() ? id : uuid;
	}
}
