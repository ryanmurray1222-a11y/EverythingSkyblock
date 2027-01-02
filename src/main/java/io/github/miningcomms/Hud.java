package io.github.miningcomms;

import dev.everythingsb.core.Panel;
import dev.everythingsb.core.Tracker.Row;
import dev.everythingsb.core.Ui;
import dev.everythingsb.util.Fmt;
import io.github.miningcomms.core.Advisor;
import io.github.miningcomms.core.Excavation;
import io.github.miningcomms.core.Prices;
import io.github.miningcomms.core.Profits;
import io.github.miningcomms.core.Rewards;
import io.github.miningcomms.core.Shaft;
import io.github.miningcomms.core.Tracker;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;

/** What the mining panels say. The shared panel code draws them, so they look like every other tracker. */
final class Hud {
	private static final long ANNOUNCE_MILLIS = 4500;
	private static final int FOSSIL = 0xFFE8B46A;
	private static final int NUCLEUS = 0xFFB58CFF;
	private static final int CORPSES_WIDTH = 176;

	private final Tracker tracker;
	private final Navigator navigator;
	private final FossilTracker fossils;
	private final ProfitTracker profits;
	private Shaft announced;
	private long announcedAt;

	Hud(Tracker tracker, Navigator navigator, FossilTracker fossils, ProfitTracker profits) {
		this.tracker = tracker;
		this.navigator = navigator;
		this.fossils = fossils;
		this.profits = profits;
	}

	/** Shows the kind of mineshaft in big letters for a few seconds. */
	void announce(Shaft shaft) {
		announced = shaft;
		announcedAt = System.currentTimeMillis();
	}

	void announcement(GuiGraphicsExtractor g, Font font) {
		if (announced == null) return;
		long age = System.currentTimeMillis() - announcedAt;
		if (age >= ANNOUNCE_MILLIS || tracker.shaft == null) {
			announced = null;
			return;
		}
		double visible = Math.min(1, Math.min(age / 250.0, (ANNOUNCE_MILLIS - age) / 700.0));
		// Nearly invisible text is drawn solid by the game, so stop just before that.
		int alpha = (int) (visible * 255);
		if (alpha < 8) return;

		// Big, but never wider than the screen.
		float scale = Math.min(3, (g.guiWidth() - 20f) / font.width(announced.name()));
		big(g, font, announced.name(), g.guiHeight() * 0.25f, scale, announced.color() & 0xFFFFFF | alpha << 24);
		if (!announced.detail().isEmpty()) {
			big(g, font, announced.detail(), g.guiHeight() * 0.25f + 10 * scale + 2, 1.3f, 0xFFFFFF | alpha << 24);
		}
	}

	private static void big(GuiGraphicsExtractor g, Font font, String text, float y, float scale, int color) {
		g.pose().pushMatrix();
		g.pose().translate(g.guiWidth() / 2f, y);
		g.pose().scale(scale, scale);
		g.text(font, text, -font.width(text) / 2, 0, color, true);
		g.pose().popMatrix();
	}

	/** Trip progress just below the crosshair: where to, which way, how far, and how much is done. */
	void meter(GuiGraphicsExtractor g, Minecraft client) {
		if (!navigator.isActive() || !tracker.data.showMeter) return;
		double progress = navigator.progress();
		var spec = new Panel.Spec(navigator.label(), percent(progress), Ui.GREEN,
				List.of(Row.bar("Distance", navigator.direction(client.player), Ui.GREEN, (float) progress)));
		float scale = tracker.data.meterScale / 100f;
		int width = Panel.width(client.font, spec, false);
		int height = Panel.height(client.font, spec, width, false);
		int y = (int) Math.min(g.guiHeight() * tracker.data.meterHeight / 100f, g.guiHeight() - height * scale - 2);
		dev.everythingsb.core.Hud.draw(g, client.font, spec, (int) ((g.guiWidth() - width * scale) / 2), y, scale, -1, -1, null, null);
	}

	// ---- Commissions ----

	String title() {
		if (fossils.isHere()) return "Fossil Excavation";
		if (tracker.shaft != null) return tracker.shaft.name();
		return tracker.inMineshaft() ? "Glacite Mineshaft" : tracker.inTunnels ? "Glacite Tunnels" : "Dwarven Mines";
	}

	int accent() {
		if (fossils.isHere()) return FOSSIL;
		if (tracker.shaft != null) return tracker.shaft.color();
		return tracker.inTunnels || tracker.inMineshaft() ? Ui.BLUE : Ui.ACCENT;
	}

	long activeMillis() {
		return fossils.isHere() ? fossils.dig.activeMillis() : tracker.activeMillis();
	}

	/** @param extra the skill and pet lines every tracker has */
	List<Row> rows(LocalPlayer player, List<Row> extra) {
		return fossils.isHere() ? fossilRows() : commissionRows(player, extra);
	}

	private List<Row> commissionRows(LocalPlayer player, List<Row> extra) {
		Tracker t = tracker;
		long now = System.currentTimeMillis();
		List<Row> rows = new ArrayList<>();
		rows.add(Row.section("SESSION", "TOTAL", "PER HOUR"));
		rows.add(Row.stat("Commissions", String.valueOf(t.commissions), rate(t.perHour(t.commissions)), Ui.WHITE));
		rows.add(Row.stat("HotM XP", "~" + Fmt.num(t.totalXp()), rate(t.perHour(t.totalXp())), Ui.WHITE));
		rows.add(Row.stat("XP per commission", "~" + number(Math.round(t.xpPerCommission())), "", Ui.WHITE));
		powder(rows, "Mithril powder", Tracker.Powder.MITHRIL, Ui.ACCENT);
		powder(rows, "Gemstone powder", Tracker.Powder.GEMSTONE, Ui.PURPLE);
		powder(rows, "Glacite powder", Tracker.Powder.GLACITE, Ui.BLUE);
		if (t.data.goalXp > 0) rows.add(Row.stat("XP to goal", number(t.data.goalXp), eta(), Ui.GOLD));
		int bonusDone = Rewards.DAILY_BONUS_COUNT - t.dailyBonusLeft(now);
		rows.add(Row.value("Daily bonus", bonusDone + "/" + Rewards.DAILY_BONUS_COUNT, bonusDone >= Rewards.DAILY_BONUS_COUNT ? Ui.DIM : Ui.GOLD));
		rows.addAll(extra);

		rows.add(Row.line());
		rows.add(Row.section("COMMISSIONS", null, null));
		if (t.active.isEmpty()) rows.add(Row.tip("Waiting for the tab list"));
		String best = Advisor.best(t);
		t.active.forEach((name, progress) -> {
			boolean done = progress >= 1;
			rows.add(Row.bar(name, done ? "DONE" : percent(progress), done ? Ui.GREEN : name.equals(best) ? Ui.GOLD : Ui.ACCENT, (float) (double) progress));
		});

		rows.add(Row.line());
		rows.add(Row.section("CORPSES LOOTED", null, null));
		rows.add(Row.canvas(CORPSES_WIDTH, 19, (g, f) -> {
			corpse(g, f, "Lapis", 0, 0, 0xFF6F8CFF);
			corpse(g, f, "Umber", 1, 0, 0xFFE0935A);
			corpse(g, f, "Tungsten", 0, 11, 0xFFC3CAD6);
			corpse(g, f, "Vanguard", 1, 11, 0xFF7FE9F0);
		}));

		if (navigator.isActive()) {
			double progress = navigator.progress();
			rows.add(Row.line());
			rows.add(Row.bar(navigator.label(), navigator.direction(player) + "  " + percent(progress), Ui.GREEN, (float) progress));
		}

		if (t.data.showTips) {
			List<String> tips = Advisor.tips(t, now);
			if (!tips.isEmpty()) {
				rows.add(Row.line());
				rows.add(Row.section("TIPS", null, null));
				for (String tip : tips) rows.add(Row.tip(tip));
			}
		}
		return rows;
	}

	private void powder(List<Row> rows, String label, Tracker.Powder type, int color) {
		long gained = tracker.powderGained.getOrDefault(type, 0L);
		rows.add(Row.stat(label, Fmt.num(gained), rate(tracker.perHour(gained)), color));
	}

	private void corpse(GuiGraphicsExtractor g, Font f, String type, int column, int y, int color) {
		int half = CORPSES_WIDTH / 2;
		String count = String.valueOf(tracker.corpses.getOrDefault(type, 0));
		g.text(f, type, column * (half + 4), y, color, true);
		g.text(f, count, column * (half + 4) + half - 4 - f.width(count), y, Ui.WHITE, true);
	}

	// ---- Fossils ----

	private List<Row> fossilRows() {
		Excavation dig = fossils.dig;
		Prices prices = fossils.bazaar.prices();
		boolean orders = tracker.data.fossilOrders;
		boolean priced = !prices.isEmpty();
		double value = Excavation.value(dig.loot, prices, orders);
		double cost = Excavation.cost(dig.digs, prices, orders);
		double profit = value - cost;
		int color = profit < 0 ? Ui.RED : Ui.GOLD;
		List<Row> rows = new ArrayList<>();
		rows.add(Row.section("SESSION", "TOTAL", "PER HOUR"));
		rows.add(Row.stat("Excavations", String.valueOf(dig.digs), hourly(dig.perHour(dig.digs)), Ui.WHITE));
		coinRow(rows, "Loot value", value, dig.perHour(value), Ui.WHITE, priced);
		coinRow(rows, "Scrap used", -cost, dig.perHour(-cost), Ui.RED, priced);
		coinRow(rows, "Profit", profit, dig.perHour(profit), color, priced);
		rows.add(Row.stat("Profit per dig", priced && dig.digs > 0 ? Fmt.num(profit / dig.digs) : "--", "", color));
		rows.add(Row.stat("Glacite powder", Fmt.num(dig.powder()), hourly(dig.perHour(dig.powder())), Ui.BLUE));
		rows.add(Row.stat("Fossils found", String.valueOf(dig.fossils), dig.digs == 0 ? "" : Math.round(dig.fossils * 100.0 / dig.digs) + "%", Ui.PURPLE));
		if (dig.digs > 0) {
			double latest = Excavation.value(dig.last, prices, orders) - Excavation.cost(1, prices, orders);
			rows.add(Row.stat("Last dig", priced ? Fmt.num(latest) : "--", "", latest < 0 ? Ui.RED : Ui.GREEN));
		}
		loot(rows, dig.loot, "Nothing yet. Start digging!", prices, orders);
		return rows;
	}

	// ---- Profit ----

	static int color(Profits.Place place) {
		return switch (place) {
			case DWARVEN -> Ui.ACCENT;
			case TUNNELS -> Ui.BLUE;
			case NUCLEUS -> NUCLEUS;
			case GEMS -> Ui.PURPLE;
		};
	}

	List<Row> profitRows(Profits.Place place, List<Row> extra) {
		Profits.Ledger ledger = profits.profits.ledger(place);
		Prices prices = profits.bazaar.prices();
		boolean orders = tracker.data.fossilOrders;
		boolean priced = !prices.isEmpty();
		double value = Excavation.value(ledger.loot, prices, orders);
		double cost = Profits.cost(ledger.costs, prices, orders);
		double profit = value - cost;
		int color = profit < 0 ? Ui.RED : Ui.GOLD;
		List<Row> rows = new ArrayList<>();
		rows.add(Row.section("SESSION", "TOTAL", "PER HOUR"));
		rows.add(Row.stat(place.counts, number(ledger.count), hourly(ledger.perHour(ledger.count)), Ui.WHITE));
		if (place.hasCosts) {
			coinRow(rows, "Loot value", value, ledger.perHour(value), Ui.WHITE, priced);
			coinRow(rows, place == Profits.Place.NUCLEUS ? "Keys and parts" : "Keys used", -cost, ledger.perHour(-cost), Ui.RED, priced);
		}
		coinRow(rows, "Profit", profit, ledger.perHour(profit), color, priced);
		// Costs are paid during a run, so compare finished runs with the loot they gave.
		if (!place.each.isEmpty()) rows.add(Row.stat(place.each, priced && ledger.count > 0 ? Fmt.num(profit / ledger.count) : "--", "", color));
		Profits.Bundle last = profits.profits.last(place);
		if (last != null) {
			double latest = Profits.profit(last.loot(), last.costs(), prices, orders);
			rows.add(Row.stat(place == Profits.Place.NUCLEUS ? "Last run" : "Last corpse", priced ? Fmt.num(latest) : "--", "", latest < 0 ? Ui.RED : Ui.GREEN));
		}
		rows.addAll(extra);
		loot(rows, ledger.loot, "Nothing yet", prices, orders);
		if (place != Profits.Place.NUCLEUS && !profits.profits.sacksSeen && ledger.activeMillis() > 90_000) {
			rows.add(Row.tip("No [Sacks] messages yet. Turn on sack notifications in SkyBlock's settings."));
		}
		return rows;
	}

	/** Adds the most valuable items to a panel. */
	private static void loot(List<Row> rows, Map<String, Long> all, String empty, Prices prices, boolean orders) {
		rows.add(Row.line());
		rows.add(Row.section("ITEMS", "COUNT", "VALUE"));
		List<Map.Entry<String, Long>> items = all.entrySet().stream().filter(e -> !Excavation.isPowder(e.getKey()))
				.sorted((a, b) -> Double.compare(Excavation.value(b.getKey(), b.getValue(), prices, orders),
						Excavation.value(a.getKey(), a.getValue(), prices, orders))).toList();
		if (items.isEmpty()) rows.add(Row.tip(empty));
		int most = 8;
		for (Map.Entry<String, Long> item : items.subList(0, Math.min(most, items.size()))) {
			double worth = Excavation.value(item.getKey(), item.getValue(), prices, orders);
			rows.add(Row.stat(item.getKey().replace(" Gemstone", ""), Fmt.num(item.getValue()), worth < 0 ? "no price" : Fmt.num(worth), worth < 0 ? Ui.DIM : Ui.GOLD));
		}
		if (items.size() > most) rows.add(Row.tip((items.size() - most) + " more counted in the profit"));
	}

	private static void coinRow(List<Row> rows, String label, double total, double perHour, int color, boolean priced) {
		rows.add(Row.stat(label, priced ? Fmt.num(total) : "--", !priced || Double.isNaN(perHour) ? "--" : Fmt.num(perHour), color));
	}

	// ---- Text ----

	private static String percent(double progress) {
		return Math.round(progress * 100) + "%";
	}

	/** Coin amounts in chat, with a plus sign if wanted. */
	static String coins(double value, boolean plus) {
		return (plus && value > 0 ? "+" : "") + Fmt.num(value);
	}

	private String eta() {
		double perHour = tracker.perHour(tracker.totalXp());
		return perHour <= 0 ? "--" : duration((long) (tracker.data.goalXp / perHour * 3_600_000));
	}

	private static String hourly(double value) {
		return Double.isNaN(value) ? "--" : rate(value);
	}

	static String rate(double value) {
		if (value < 0) return "--";
		if (value == 0) return "0";
		return value < 100 ? String.format(Locale.US, "%.1f", value) : Fmt.num(value);
	}

	static String number(long value) {
		return String.format(Locale.US, "%,d", value);
	}

	static String duration(long millis) {
		long minutes = millis / 60_000;
		return minutes >= 60 ? minutes / 60 + "h " + minutes % 60 + "m" : minutes + "m " + millis / 1000 % 60 + "s";
	}
}
