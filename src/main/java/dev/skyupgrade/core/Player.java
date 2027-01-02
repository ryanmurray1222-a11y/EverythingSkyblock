package dev.skyupgrade.core;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * Everything known about the player. Pets, accessories and attributes are only suggested once their menu has been
 * read, because otherwise the mod would recommend things the player already has.
 */
public final class Player {
	public final Collection<OwnedItem> items;
	public final Map<String, Integer> levels;
	public Map<String, Integer> attributes = new HashMap<>();
	public boolean petsRead;
	public boolean accessoriesRead;

	/** Learns the least the player must have done from the gear they own, for levels that no menu has shown yet. */
	public Player inferLevels(GameData data) {
		Map<String, Integer> known = new HashMap<>(levels);
		for (OwnedItem item : items) {
			ItemDef def = data.items.get(item.id);
			if (def == null) continue;
			for (Requirement need : def.requirements()) {
				if (!need.key().isEmpty()) known.merge(Requirement.AT_LEAST + need.key(), need.level(), Math::max);
			}
		}
		Player player = new Player(items, known);
		player.attributes = attributes;
		player.petsRead = petsRead;
		player.accessoriesRead = accessoriesRead;
		return player;
	}

	public Player(Collection<OwnedItem> items, Map<String, Integer> levels) {
		this.items = items;
		this.levels = levels;
	}
}
