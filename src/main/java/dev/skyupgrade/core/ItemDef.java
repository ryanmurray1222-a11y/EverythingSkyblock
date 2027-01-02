package dev.skyupgrade.core;

import java.util.List;
import java.util.Map;

/** A SkyBlock item as described by Hypixel's public item list. */
public record ItemDef(String id, String name, String category, String tier, Stats stats,
		List<Requirement> requirements, List<GemSlot> gemSlots, boolean soulbound, Dungeon dungeon, List<Cost> stars,
		boolean rift) {

	/** Whether an item gets stronger in dungeons: always, after paying to convert it, or never. */
	public record Dungeon(boolean always, Cost conversion) {
		public boolean possible() {
			return always || conversion != null;
		}
	}

	/** Coins and items to pay, by item id. */
	public record Cost(double coins, Map<String, Integer> items) {
	}

	/** One gemstone slot and what it costs to unlock. An empty cost means it is already open. */
	public record GemSlot(String type, double coins, Map<String, Integer> items) {
		public boolean free() {
			return coins <= 0 && items.isEmpty();
		}
	}
}
