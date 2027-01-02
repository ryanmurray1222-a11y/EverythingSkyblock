package io.github.miningcomms;

import io.github.miningcomms.core.Excavation;
import io.github.miningcomms.core.Prices;
import io.github.miningcomms.core.Routes.Point;
import io.github.miningcomms.core.Tracker;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.player.LocalPlayer;

/** Ties the excavation numbers to where the player is and to live prices. */
final class FossilTracker {
	/** The Fossil Excavator in the Fossil Research Center. */
	private static final Point EXCAVATOR = new Point(18.5, 121, 227.5);
	private static final double NEARBY = 18;

	final Excavation dig = new Excavation();
	final Bazaar bazaar = new Bazaar();
	private final Tracker tracker;
	private boolean here;
	/** Told about each dig, so the same items are not counted again when they reach the sacks. */
	Consumer<Map<String, Long>> profits = loot -> { };

	FossilTracker(Tracker tracker) {
		this.tracker = tracker;
	}

	/** True while the player is at the excavator, which is when its panel takes over from the commissions one. */
	boolean isHere() {
		return here && tracker.data.fossilProfit;
	}

	void tick(LocalPlayer player) {
		here = tracker.island.equals("Dwarven Mines") && player != null && Navigator.position(player).distance(EXCAVATOR) < NEARBY;
		dig.tick(System.currentTimeMillis(), here && !tracker.paused);
		if (isHere()) {
			bazaar.keepFresh();
		}
	}

	void onWorldChange() {
		here = false;
	}

	/** @return a summary if this message finished a dig, or null */
	String onChat(String text) {
		if (!dig.onChat(text, System.currentTimeMillis())) return null;
		profits.accept(dig.last);
		boolean orders = tracker.data.fossilOrders;
		Prices prices = bazaar.prices();
		if (prices.isEmpty() || !tracker.data.fossilProfit) return null;
		double profit = Excavation.value(dig.last, prices, orders) - Excavation.cost(1, prices, orders);
		return "Excavation: " + Hud.coins(profit, true) + " coins" + ProfitTracker.best(dig.last, prices, orders);
	}
}
