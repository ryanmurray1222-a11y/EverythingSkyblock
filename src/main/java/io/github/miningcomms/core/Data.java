package io.github.miningcomms.core;

import java.util.HashMap;
import java.util.Map;

/** Everything that is saved to config/miningcomms.json. */
public class Data {
	public boolean hudEnabled = true;
	public boolean showTips = true;
	public boolean highlightCompleted = true;
	public boolean highlightCorpses = true;
	public boolean announceShaft = true;
	public boolean fossilProfit = true;
	public boolean profitPanel = true;
	/** Whether to look up auction prices for items that are not on the Bazaar. */
	public boolean auctionPrices = true;
	/** Where the profit panel is. -1 = the bottom right corner. */
	public int profitX = -1;
	public int profitY = -1;
	public int profitScale = 80;
	/** True to value loot and scrap at order prices, false for buying and selling instantly. */
	public boolean fossilOrders = false;
	public boolean showWaypoints = true;
	/** How many of the closest spots to label for each commission. */
	public int waypointsEach = 3;
	public int hudX = 4;
	public int hudY = 60;
	public int hudScale = 100;
	/** Height of the route line above the ground, in hundredths of a block. */
	public int lineHeight = 50;
	/** Width of the route line up close, in hundredths of a block. */
	public int lineWidth = 4;
	/** The trip progress in the middle of the screen, used wherever the panel is not showing it. */
	public boolean showMeter = true;
	/** How far down the screen it sits, in percent. */
	public int meterHeight = 58;
	/** Its size, in percent. */
	public int meterScale = 70;
	/** How long the tracker stays on after the player stops holding a mining tool. */
	public int offDelaySeconds = 60;
	/** Heart of the Mountain tier, 1-10. 0 = not set. */
	public int hotmTier = 0;
	/** Overrides for base XP per commission. -1 = use the built-in number. */
	public int dwarvenXp = -1;
	public int tunnelXp = -1;
	/** HotM XP left until the player's goal. 0 = no goal. */
	public long goalXp = 0;

	public String dailyDate = "";
	public int dailyCount = 0;

	public long lifetimeCommissions = 0;
	public long lifetimeXp = 0;
	/** How long each commission takes this player, from first progress to done. */
	public Map<String, Timing> timings = new HashMap<>();

	public static class Timing {
		public int count;
		public long totalMillis;

		public long average() {
			return count == 0 ? 0 : totalMillis / count;
		}
	}
}
