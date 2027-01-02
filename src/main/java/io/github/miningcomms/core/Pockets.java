package io.github.miningcomms.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Watches the inventory for items that arrive while no menu is open, such as drops from mobs and dyes. New items wait a
 * moment before they count, so that a chat message about the same item can claim them first.
 */
public class Pockets {
	public record Stack(String name, long count) {
	}

	private static final class Arrival {
		final String id;
		final String name;
		final Profits.Place place;
		final long at;
		long count;

		Arrival(String id, String name, Profits.Place place, long count, long at) {
			this.id = id;
			this.name = name;
			this.place = place;
			this.count = count;
			this.at = at;
		}
	}

	private static final long WAIT_MILLIS = 2500;
	private static final long AFTER_MENU_MILLIS = 1500;
	private static final long AFTER_JOIN_MILLIS = 5000;
	private static final long AFTER_STASH_MILLIS = 5000;

	private final Profits profits;
	private final List<Arrival> arrivals = new ArrayList<>();
	/** What the player had at the last look, by item id, or null if that is not known. */
	private Map<String, Stack> before;
	private long quietUntil;

	public Pockets(Profits profits) {
		this.profits = profits;
	}

	/** Call when changing server. The inventory empties and fills again, which is not loot. */
	public void onWorldChange(long now) {
		count(now, true);
		before = null;
		quietUntil = now + AFTER_JOIN_MILLIS;
	}

	public void onChat(String raw, long now) {
		String text = Tracker.strip(raw).strip();
		// Picking up the stash brings back old items.
		if (text.startsWith("From stash") || text.startsWith("You picked up") && text.contains("stash")) {
			arrivals.removeIf(arrival -> now - arrival.at < AFTER_MENU_MILLIS);
			quietUntil = now + AFTER_STASH_MILLIS;
		}
	}

	public void update(Map<String, Stack> items, boolean menuOpen, long now) {
		if (menuOpen) quietUntil = Math.max(quietUntil, now + AFTER_MENU_MILLIS);
		boolean quiet = now < quietUntil;
		if (before != null) {
			Set<String> ids = new HashSet<>(before.keySet());
			ids.addAll(items.keySet());
			Map<String, Stack> gained = new HashMap<>();
			for (String id : ids) {
				Stack old = before.get(id);
				Stack stack = items.get(id);
				long change = (stack == null ? 0 : stack.count) - (old == null ? 0 : old.count);
				if (change < 0) lost(id, old.name, -change, now);
				if (change > 0) gained.put(id, new Stack(stack.name, change));
			}
			gained.forEach((id, stack) -> {
				if (quiet) profits.moved(stack.name, stack.count, now);
				else arrivals.add(new Arrival(id, stack.name, profits.placeFor(stack.name, now), stack.count, now));
			});
		}
		before = items;
		count(now, false);
	}

	private void lost(String id, String name, long count, long now) {
		for (Arrival arrival : arrivals) {
			if (!arrival.id.equals(id)) continue;
			long used = Math.min(count, arrival.count);
			arrival.count -= used;
			count -= used;
		}
		profits.putAway(name, count, now);
	}

	private void count(long now, boolean all) {
		arrivals.removeIf(arrival -> {
			if (!all && now - arrival.at < WAIT_MILLIS) return false;
			if (arrival.count > 0) profits.found(arrival.name, arrival.count, arrival.place, now);
			return true;
		});
	}
}
