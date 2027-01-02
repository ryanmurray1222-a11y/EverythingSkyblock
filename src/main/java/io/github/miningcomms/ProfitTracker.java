package io.github.miningcomms;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.miningcomms.core.Excavation;
import io.github.miningcomms.core.Pockets;
import io.github.miningcomms.core.Prices;
import io.github.miningcomms.core.Profits;
import io.github.miningcomms.core.Profits.Place;
import io.github.miningcomms.core.Tracker;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Ties the profit numbers to where the player is, so only one of them counts at a time. */
final class ProfitTracker {
	final Profits profits = new Profits();
	final Bazaar bazaar;
	private final Pockets pockets = new Pockets(profits);
	private int ticks;
	private static final List<String> RARITIES = List.of("Common", "Uncommon", "Rare", "Epic", "Legendary", "Mythic");
	private static final List<EquipmentSlot> WORN = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND);

	private final Tracker tracker;
	private final FossilTracker fossils;
	/** Killing what was fished up is still fishing. */
	private static final long FISHING_MILLIS = 60_000;

	private long lastTool = Long.MIN_VALUE / 2;
	private long lastRod = Long.MIN_VALUE / 2;
	private Place shown = Place.TUNNELS;

	ProfitTracker(Tracker tracker, FossilTracker fossils) {
		this.tracker = tracker;
		this.fossils = fossils;
		this.bazaar = fossils.bazaar;
	}

	void tick(LocalPlayer player, boolean holdingTool, boolean holdingRod) {
		long now = System.currentTimeMillis();
		if (holdingTool) {
			lastTool = now;
			lastRod = Long.MIN_VALUE / 2;
		}
		if (holdingRod) lastRod = now;
		boolean hollows = tracker.island.equals("Crystal Hollows");
		Place region = player == null ? null : hollows ? Place.GEMS
				: tracker.inMineshaft() || tracker.inTunnels ? Place.TUNNELS
				: tracker.island.equals("Dwarven Mines") ? Place.DWARVEN : null;
		// Gemstones only count with a pickaxe or drill in hand.
		boolean working = hollows ? holdingTool : tracker.isOn() && !fossils.isHere();
		boolean searching = now - lastTool <= tracker.data.offDelaySeconds * 1000L;
		profits.paused = tracker.paused;
		profits.tick(now, region, hollows && player != null && inNucleus(player), tracker.inMineshaft(), working,
				searching, now - lastRod < FISHING_MILLIS);
		if (showing() != null) {
			bazaar.keepFresh();
		}
		// Only in the mining areas, where there is something to count.
		if (player != null && region != null && ++ticks % 4 == 0) {
			Screen screen = Minecraft.getInstance().gui.screen();
			boolean menuOpen = screen instanceof AbstractContainerScreen<?> && !(screen instanceof InventoryScreen);
			pockets.update(items(player), menuOpen, now);
		}
	}

	void onWorldChange() {
		pockets.onWorldChange(System.currentTimeMillis());
	}

	/** Everything the player carries or wears, by SkyBlock id. */
	private static Map<String, Pockets.Stack> items(LocalPlayer player) {
		Map<String, Pockets.Stack> items = new HashMap<>();
		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) add(items, stack);
		for (EquipmentSlot slot : WORN) add(items, player.getItemBySlot(slot));
		// An item being moved with the mouse is still the player's.
		add(items, player.containerMenu.getCarried());
		return items;
	}

	private static void add(Map<String, Pockets.Stack> items, ItemStack stack) {
		if (stack == null || stack.isEmpty()) return;
		CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
		String id = tag.getStringOr("id", "");
		if (id.isEmpty()) return;
		String name = Tracker.strip(stack.getHoverName().getString()).replaceAll("^[^\\p{L}\\p{N}\\[]+", "").strip();
		if (id.equals("ENCHANTED_BOOK")) {
			name = book(tag.getCompoundOrEmpty("enchantments"));
			if (name.isEmpty()) return;
			id = Prices.idOf(name);
		} else if (id.equals("PET")) {
			id = pet(tag.getStringOr("petInfo", ""));
			if (id.isEmpty()) return;
			name = name.replaceFirst("^\\[Lvl \\d+] ", "") + " Pet (" + RARITIES.get(id.charAt(id.length() - 1) - '0') + ")";
			Prices.learn(name, id);
		} else {
			Prices.learn(name, id);
		}
		Pockets.Stack old = items.get(id);
		items.put(id, new Pockets.Stack(name, stack.getCount() + (old == null ? 0 : old.count())));
	}

	/** Books with several enchantments have no single price, so they are left out. */
	private static String book(CompoundTag enchantments) {
		if (enchantments.keySet().size() != 1) return "";
		String key = enchantments.keySet().iterator().next();
		int level = enchantments.getIntOr(key, 0);
		if (level < 1 || level > 10) return "";
		StringBuilder name = new StringBuilder();
		for (String word : key.split("_")) {
			if (!word.isEmpty()) name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1)).append(' ');
		}
		return name + List.of("I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X").get(level - 1);
	}

	/** Auction prices list pets by kind and rarity, such as GLACITE_GOLEM;4. */
	private static String pet(String info) {
		try {
			JsonObject json = JsonParser.parseString(info).getAsJsonObject();
			int rarity = RARITIES.indexOf(json.get("tier").getAsString().charAt(0) + json.get("tier").getAsString().substring(1).toLowerCase(Locale.ROOT));
			return rarity < 0 ? "" : json.get("type").getAsString() + ";" + rarity;
		} catch (RuntimeException e) {
			return "";
		}
	}

	private static boolean inNucleus(LocalPlayer player) {
		return player.getX() >= 462 && player.getX() <= 564 && player.getZ() >= 461 && player.getZ() <= 565
				&& player.getY() >= 63 && player.getY() <= 181;
	}

	/** @return the tracker to show, or null if none belongs on screen now */
	Place showing() {
		if (!tracker.data.profitPanel || fossils.isHere()) return null;
		Place place = profits.showing(System.currentTimeMillis());
		if (place != null) shown = place;
		return place;
	}

	/** The one shown most recently, for the settings menu. */
	Place latest() {
		return shown;
	}

	/** @return a summary if this message finished a corpse or a run, or null */
	String onChat(Component message) {
		long now = System.currentTimeMillis();
		String text = message.getString();
		if (Tracker.strip(text).startsWith("[Sacks]")) {
			// One part of the message lists what was added when hovered over, another what was removed.
			String details = hover(message, "Added") + "\n" + hover(message, "Removed");
			profits.onSacks(text, details, now);
			return null;
		}
		pockets.onChat(text, now);
		Profits.Bundle done = profits.onChat(text, now);
		Prices prices = bazaar.prices();
		if (done == null || prices.isEmpty() || !tracker.data.profitPanel) return null;
		boolean orders = tracker.data.fossilOrders;
		String title = done.place() == Place.TUNNELS ? done.name() + " corpse" : done.name();
		return title + ": " + Hud.coins(Profits.profit(done.loot(), done.costs(), prices, orders), true) + " coins" + best(done.loot(), prices, orders);
	}

	/** Names the three most valuable items. */
	static String best(Map<String, Long> loot, Prices prices, boolean orders) {
		String best = loot.entrySet().stream().filter(e -> Excavation.value(e.getKey(), e.getValue(), prices, orders) > 0)
				.sorted((a, b) -> Double.compare(Excavation.value(b.getKey(), b.getValue(), prices, orders), Excavation.value(a.getKey(), a.getValue(), prices, orders)))
				.limit(3).map(e -> e.getKey() + (e.getValue() > 1 ? " x" + e.getValue() : "")).collect(Collectors.joining(", "));
		return best.isEmpty() ? "." : ". Best: " + best + ".";
	}

	private static String hover(Component part, String start) {
		if (part.getStyle().getHoverEvent() instanceof HoverEvent.ShowText show) {
			String text = show.value().getString();
			if (Tracker.strip(text).strip().startsWith(start)) return text;
		}
		for (Component sibling : part.getSiblings()) {
			String text = hover(sibling, start);
			if (!text.isEmpty()) return text;
		}
		return "";
	}

	String summary() {
		Prices prices = bazaar.prices();
		if (prices.isEmpty()) return "No Bazaar prices yet. They load when you start mining.";
		boolean orders = tracker.data.fossilOrders;
		StringBuilder text = new StringBuilder("Profit this session:");
		double total = 0;
		for (Place place : Place.values()) {
			Profits.Ledger ledger = profits.ledger(place);
			double profit = Profits.profit(ledger.loot, ledger.costs, prices, orders);
			total += profit;
			double rate = ledger.perHour(profit);
			text.append("\n").append(name(place)).append(": ").append(Hud.coins(profit, true))
					.append(Double.isNaN(rate) ? "" : " (" + Hud.coins(rate, true) + "/h)");
		}
		double fossil = Excavation.value(fossils.dig.loot, prices, orders) - Excavation.cost(fossils.dig.digs, prices, orders);
		return text + "\nFossils: " + Hud.coins(fossil, true) + "\nTotal: " + Hud.coins(total + fossil, true);
	}

	static String name(Place place) {
		return switch (place) {
			case DWARVEN -> "Dwarven commissions";
			case TUNNELS -> "Tunnels and mineshafts";
			case NUCLEUS -> "Crystal Nucleus";
			case GEMS -> "Gemstone mining";
		};
	}
}
