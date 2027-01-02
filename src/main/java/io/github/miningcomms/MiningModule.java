package io.github.miningcomms;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.everythingsb.core.Containers;
import dev.everythingsb.core.Focus;
import dev.everythingsb.core.Keys;
import dev.everythingsb.core.Menu;
import dev.everythingsb.core.Module;
import dev.everythingsb.core.Page;
import dev.everythingsb.core.Ui;
import dev.everythingsb.util.Config.HudPos;
import dev.everythingsb.util.Fmt;
import dev.everythingsb.util.Pet;
import dev.everythingsb.util.Place;
import dev.everythingsb.util.Ranks;
import dev.everythingsb.util.Rates;
import dev.everythingsb.util.SkillXp;
import dev.everythingsb.util.Stacks;
import io.github.miningcomms.core.Data;
import io.github.miningcomms.core.Excavation;
import io.github.miningcomms.core.Prices;
import io.github.miningcomms.core.Profits;
import io.github.miningcomms.core.Routes;
import io.github.miningcomms.core.Shaft;
import io.github.miningcomms.core.Tracker;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Mining: commissions, corpses, fossils, profit and routes. This is the Mining Commission Tracker, run as a part of
 * Everything Skyblock: it gets ticks and chat from there, and its panels and settings use the shared look.
 */
public final class MiningModule implements Module, dev.everythingsb.core.Tracker {
	static final Logger LOGGER = LoggerFactory.getLogger("miningcomms");
	private static final int COMPLETED_COLOR = 0x8055FF55;
	private static final long RECENT_MILLIS = 300_000;
	private static Tracker tracker;

	private final Navigator navigator = new Navigator();
	private final FossilTracker fossils;
	private final ProfitTracker profits;
	private final Hud hud;
	private final Waypoints waypoints;
	private final Corpses corpses;
	private final Profit profit = new Profit();
	private final SkillXp xp = new SkillXp("Mining");
	private final Pet pet = new Pet("mining", () -> this.workedMillis);
	/** What has been passed on to the best coins per hour list, by place. */
	private final Map<String, Recorded> recorded = new HashMap<>();
	private long workedMillis;
	private long workedAt;
	private long lastTick = System.currentTimeMillis();
	private int ticks;
	private boolean working;
	private boolean confirmReset;

	public MiningModule() {
		tracker = new Tracker(Config.load());
		fossils = new FossilTracker(tracker);
		profits = new ProfitTracker(tracker, fossils);
		fossils.profits = loot -> profits.profits.alreadyCounted(loot, System.currentTimeMillis());
		hud = new Hud(tracker, navigator, fossils, profits);
		waypoints = new Waypoints(tracker, navigator);
		corpses = new Corpses(tracker);
	}

	@Override
	public String id() {
		return "mining";
	}

	@Override
	public String name() {
		return "Mining";
	}

	private boolean enabled() {
		return !dev.everythingsb.util.Config.INSTANCE.disabled.contains(id());
	}

	@Override
	public void init() {
		pet.resetRate();
		pet.registerPicker(Keys.PET_MINING);
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> {
			Commands.register(dispatcher, tracker, navigator, fossils, profits);
			NavCommand.register(dispatcher, navigator);
		});
		RouteRenderer routes = new RouteRenderer(navigator, tracker.data);
		LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
			if (!enabled()) return;
			routes.render(context);
			waypoints.render(context);
			corpses.render(context);
		});
	}

	@Override
	public void tick(Minecraft client) {
		LocalPlayer player = client.player;
		long now = System.currentTimeMillis();
		long elapsed = now - lastTick;
		lastTick = now;
		// The same price setting as everywhere else.
		tracker.data.fossilOrders = dev.everythingsb.util.Config.INSTANCE.priceMode == dev.everythingsb.util.Config.PriceMode.SELL_OFFER;
		int seenTier = dev.everythingsb.util.Config.INSTANCE.progress.hotmTier;
		if (seenTier > tracker.data.hotmTier && seenTier <= 10) tracker.data.hotmTier = seenTier;

		List<String> held = textOf(player.getMainHandItem());
		boolean holdingTool = Tracker.isMiningTool(held);
		tracker.tick(now, holdingTool);
		fossils.tick(player);
		profits.tick(player, holdingTool, Tracker.isFishingRod(held));
		tracker.inTunnels = tracker.island.equals("Dwarven Mines") && Routes.isInTunnels(player.getY(), player.getZ());
		boolean mining = tracker.inMines() || tracker.island.equals("Crystal Hollows");
		if (mining && (holdingTool || fossils.isHere())) workedAt = now;
		working = !tracker.paused && mining && (tracker.isOn() || profits.showing() != null) && Focus.mine(tracker.inMines() ? this : profit);
		if (working) workedMillis += Math.min(elapsed, 1000);

		if (++ticks % 20 == 0) {
			tracker.onTabList(tabList(client));
			navigator.setIsland(tracker.island);
			xp.tab(Place.tab, !working);
			readPet();
			record();
			leftTheMines();
			if (tracker.shaft == null && tracker.inMineshaft()) {
				tracker.shaft = Shaft.fromSidebar(Place.board);
				if (tracker.shaft != null && tracker.data.announceShaft) hud.announce(tracker.shaft);
			}
		}
		String message = navigator.tick(client);
		if (message != null) player.sendSystemMessage(message(message));
		if (ticks % 5 == 0) {
			waypoints.update(player);
			String seen = corpses.scan(client);
			if (seen != null) player.sendSystemMessage(message(seen));
		}
		if (ticks % 1200 == 0) Rates.save();
	}

	/** Every mineshaft is a new lobby, so a session only ends once you are somewhere without commissions or crystals. */
	private void leftTheMines() {
		if (tracker.island.isEmpty() || tracker.inMines() || tracker.island.equals("Crystal Hollows")) return;
		if (workedMillis > 0 || tracker.commissions > 0) resetTracker();
	}

	/** The tab list with the spaces in front of its lines, because those tell headings and entries apart. */
	private static List<String> tabList(Minecraft client) {
		if (client.getConnection() == null) return List.of();
		List<PlayerInfo> players = new ArrayList<>(client.getConnection().getListedOnlinePlayers());
		players.sort(Comparator.comparing((PlayerInfo p) -> p.getTeam() == null ? "" : p.getTeam().getName())
				.thenComparing(p -> p.getProfile().name()));
		List<String> lines = new ArrayList<>();
		for (PlayerInfo p : players) if (p.getTabListDisplayName() != null) lines.add(p.getTabListDisplayName().getString());
		return lines;
	}

	private void readPet() {
		boolean inPet = false;
		for (String line : Place.tab) {
			if (line.startsWith("Pet:")) inPet = true;
			else if (line.isEmpty()) inPet = false;
			if (inPet) {
				pet.line(line);
				pet.progress(line);
			}
		}
	}

	// ---- Best coins per hour ----

	private static final class Recorded {
		private final Map<String, Long> items = new HashMap<>();
		private long millis;
	}

	private void record() {
		for (Profits.Place place : Profits.Place.values()) {
			Profits.Ledger ledger = profits.profits.ledger(place);
			record(ProfitTracker.name(place), ledger.loot, ledger.costs, ledger.activeMillis());
		}
		record("Fossils", fossils.dig.loot, Map.of(Excavation.SCRAP, (long) fossils.dig.digs), fossils.dig.activeMillis());
	}

	/** Adds what is new since last time, so the list can value it at today's prices later. */
	private void record(String place, Map<String, Long> loot, Map<String, Long> costs, long millis) {
		if (millis == 0 && loot.isEmpty()) return;
		Recorded before = recorded.computeIfAbsent(place, k -> new Recorded());
		Rates.Rate rate = Rates.at("mining", place);
		rate.ms += Math.max(0, millis - before.millis);
		before.millis = millis;
		loot.forEach((name, amount) -> record(rate, before, name, amount, 1));
		costs.forEach((name, amount) -> record(rate, before, name, amount, -1));
	}

	private static void record(Rates.Rate rate, Recorded before, String name, long amount, int sign) {
		if (Excavation.isPowder(name)) return;
		Long old = before.items.put(sign + name, amount);
		long change = amount - (old == null ? 0 : old);
		if (change != 0) rate.items.merge(Prices.idOf(name), (double) change * sign, Double::sum);
	}

	/** For the place mined last, or 0 without enough time there. */
	public double coinsPerHour() {
		Profits.Ledger ledger = profits.profits.ledger(profits.latest());
		double rate = ledger.perHour(Profits.profit(ledger.loot, ledger.costs, profits.bazaar.prices(), tracker.data.fossilOrders));
		return Double.isNaN(rate) ? 0 : Math.max(0, rate);
	}

	// ---- Chat and menus ----

	@Override
	public void chat(Component message, boolean overlay) {
		if (overlay) {
			xp.bar(Stacks.clean(message.getString()), !working);
			return;
		}
		String text = message.getString();
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) return;
		String looted = Tracker.lootedCorpse(text);
		if (looted != null) corpses.onLooted(looted, player);
		String dug = fossils.onChat(text);
		if (dug != null) player.sendSystemMessage(message(dug));
		String earned = profits.onChat(message);
		// Corpses already get a message of their own, with the key and lifetime total.
		boolean told = earned != null && earned.matches("\\w+ corpse: .*") && !dev.everythingsb.util.Config.INSTANCE.disabled.contains("corpses");
		if (earned != null && !told) player.sendSystemMessage(message(earned));
		String completed = tracker.onChat(text, System.currentTimeMillis());
		if (completed != null) {
			navigator.onCompleted(completed);
			profits.profits.onCommission();
			save();
		}
	}

	@Override
	public void menuUnder(GuiGraphicsExtractor graphics, Containers.View view, int mouseX, int mouseY) {
		if (!tracker.data.highlightCompleted || !view.title().equals("Commissions")) return;
		for (Slot slot : view.slots()) {
			if (slot.getItem().isEmpty() || !isCompleted(textOf(slot.getItem()))) continue;
			int x = view.left() + slot.x;
			int y = view.top() + slot.y;
			graphics.fill(x, y, x + 16, y + 16, COMPLETED_COLOR);
		}
	}

	/** Only watches right clicks on a commission. The menu still gets them as normal. */
	@Override
	public boolean menuClick(Containers.View view, double x, double y, int button) {
		if (button != 1 || !view.title().equals("Commissions")) return false;
		// The game and the backup can both report one click.
		if (System.currentTimeMillis() - clickedAt < 50) return false;
		clickedAt = System.currentTimeMillis();
		for (Slot slot : view.slots()) {
			int left = view.left() + slot.x;
			int top = view.top() + slot.y;
			if (x >= left && x < left + 16 && y >= top && y < top + 16 && !slot.getItem().isEmpty()) onCommissionClicked(textOf(slot.getItem()));
		}
		return false;
	}
	private long clickedAt;

	/** The item's name and description, without colour codes. */
	private static List<String> textOf(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return List.of();
		List<String> lines = new ArrayList<>();
		lines.add(Stacks.name(stack).strip());
		Stacks.lore(stack).forEach(line -> lines.add(line.strip()));
		return lines;
	}

	private static boolean isCompleted(List<String> lines) {
		return lines.stream().anyMatch(line -> line.contains("COMPLETED"));
	}

	private void onCommissionClicked(List<String> lines) {
		LocalPlayer player = Minecraft.getInstance().player;
		// Finished: the click claims it, so there is nowhere to go.
		if (player == null || isCompleted(lines)) return;
		for (String text : lines) {
			Routes.Destination destination = Routes.destinationFor(text);
			if (destination == null) continue;
			player.sendSystemMessage(message(navigator.start(text, destination, player)));
			return;
		}
		// Not a place we know. Only say so if this really is one of the commissions.
		for (String text : lines) {
			if (tracker.active.keySet().stream().anyMatch(active -> active.equalsIgnoreCase(text))) {
				player.sendSystemMessage(message(text + " has no fixed location, so there's no route for it."));
				return;
			}
		}
	}

	static void save() {
		Config.save(tracker.data);
	}

	static Component message(String text) {
		return Component.literal("§3[SE] §7" + text);
	}

	@Override
	public void shutdown() {
		save();
		Rates.save();
	}

	// ---- The commissions panel ----

	@Override
	public void hud(GuiGraphicsExtractor graphics, Minecraft client) {
		hud.announcement(graphics, client.font);
		// The panel has the trip on it already.
		if (!(showing() && Focus.shows(this)) || fossils.isHere()) hud.meter(graphics, client);
	}

	@Override
	public String trackerTitle() {
		return hud.title();
	}

	@Override
	public String headerText() {
		return Fmt.time(hud.activeMillis());
	}

	@Override
	public int accent() {
		return hud.accent();
	}

	@Override
	public HudPos hudPos() {
		return dev.everythingsb.util.Config.INSTANCE.miningHud;
	}

	@Override
	public boolean showing() {
		// Stays for a whole trip, even one longer than the turn-off delay.
		return tracker.data.hudEnabled && (fossils.isHere() || tracker.isOn() || navigator.isActive() && tracker.inMines());
	}

	@Override
	public boolean recent() {
		return tracker.data.hudEnabled && tracker.inMines() && (tracker.paused || System.currentTimeMillis() - workedAt < RECENT_MILLIS);
	}

	@Override
	public long workedAt() {
		return workedAt;
	}

	@Override
	public boolean paused() {
		return tracker.paused;
	}

	@Override
	public void togglePause() {
		tracker.paused = !tracker.paused;
	}

	@Override
	public void resetTracker() {
		tracker.resetSession();
		fossils.dig.reset();
		profits.profits.reset();
		recorded.clear();
		workedMillis = 0;
		xp.reset();
		pet.resetRate();
	}

	@Override
	public void newLobby() {
		tracker.onWorldChange();
		navigator.onWorldChange();
		corpses.clear();
		fossils.onWorldChange();
		profits.onWorldChange();
		// A gap this long means the game was left, not just the lobby.
		if (System.currentTimeMillis() - lastTick > 30_000) resetTracker();
		save();
	}

	private List<Row> skillRows() {
		List<Row> rows = new ArrayList<>();
		rows.add(Row.value((pet.name == null ? "Pet" : pet.name) + " to 100", pet.eta(), Ui.GREEN));
		xp.rows(rows, workedMillis);
		Ranks.add(rows, "Mining");
		return rows;
	}

	@Override
	public List<Row> rows() {
		return hud.rows(Minecraft.getInstance().player, skillRows());
	}

	// ---- The profit panel ----

	/** Shown next to the commissions, and by itself in the Crystal Hollows. */
	public Module profit() {
		return profit;
	}

	private final class Profit implements Module, dev.everythingsb.core.Tracker {
		@Override
		public String id() {
			return "miningprofit";
		}

		@Override
		public String name() {
			return "Mining Profit";
		}

		/** Beside the commissions it belongs to them, so both may be up at once. */
		@Override
		public boolean activity() {
			return !(tracker.inMines() && tracker.data.hudEnabled);
		}

		@Override
		public boolean showing() {
			return enabled() && profits.showing() != null && (activity() || Focus.shows(MiningModule.this));
		}

		@Override
		public boolean recent() {
			return enabled() && tracker.data.profitPanel && (profits.showing() != null || tracker.paused)
					&& (activity() || Focus.shows(MiningModule.this));
		}

		@Override
		public long workedAt() {
			return workedAt;
		}

		@Override
		public String trackerTitle() {
			return profits.latest().title;
		}

		@Override
		public String headerText() {
			return Fmt.time(profits.profits.ledger(profits.latest()).activeMillis());
		}

		@Override
		public int accent() {
			return Hud.color(profits.latest());
		}

		@Override
		public HudPos hudPos() {
			var config = dev.everythingsb.util.Config.INSTANCE;
			// Until it has been moved, on the other side of the screen from the commissions.
			if (config.miningProfitHud.x == 9999) {
				config.miningProfitHud.x = config.miningHud.x >= 200 ? 4 : 9998;
				config.miningProfitHud.y = config.miningHud.y;
			}
			return config.miningProfitHud;
		}

		@Override
		public boolean paused() {
			return tracker.paused;
		}

		@Override
		public void togglePause() {
			MiningModule.this.togglePause();
		}

		@Override
		public void resetTracker() {
			MiningModule.this.resetTracker();
		}

		/** The main panel looks after the session. */
		@Override
		public void newLobby() {
		}

		@Override
		public List<Row> rows() {
			return hud.profitRows(profits.latest(), activity() ? skillRows() : List.of());
		}
	}

	// ---- Settings ----

	@Override
	public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {
		node.executes(c -> {
			Menu.open("Mining");
			return 1;
		}).then(ClientCommands.literal("reset").executes(c -> {
			resetTracker();
			return 1;
		})).then(ClientCommands.literal("pause").executes(c -> {
			togglePause();
			return 1;
		}));
	}

	@Override
	public List<Page> pages() {
		return List.of(new Page("Mining", this::page));
	}

	private static void toggle(Ui ui, String label, boolean on, Consumer<Boolean> set) {
		ui.toggle(label, on, () -> {
			set.accept(!on);
			save();
		});
	}

	private static void stepper(Ui ui, String label, String value, java.util.function.IntConsumer step) {
		ui.stepper(label, value, by -> {
			step.accept(by);
			save();
		});
	}

	private void page(Ui ui) {
		Data data = tracker.data;
		Prices prices = profits.bazaar.prices();
		ui.header("This session");
		ui.card("Commissions", rate(tracker.perHour(tracker.commissions)) + "/h", tracker.commissions + " done in " + Hud.duration(tracker.activeMillis())
				+ ", about " + Hud.number(tracker.totalXp()) + " HotM XP. All time: " + Hud.number(data.lifetimeCommissions), Ui.ACCENT, -1);
		for (Profits.Place place : Profits.Place.values()) {
			Profits.Ledger ledger = profits.profits.ledger(place);
			if (ledger.activeMillis() == 0) continue;
			double coins = Profits.profit(ledger.loot, ledger.costs, prices, data.fossilOrders);
			double perHour = ledger.perHour(coins);
			ui.card(ProfitTracker.name(place), Double.isNaN(perHour) ? "--" : Fmt.num(perHour) + "/h",
					Fmt.num(coins) + " coins in " + Hud.duration(ledger.activeMillis()), Hud.color(place), -1);
		}
		if (fossils.dig.digs > 0) {
			double coins = Excavation.value(fossils.dig.loot, prices, data.fossilOrders) - Excavation.cost(fossils.dig.digs, prices, data.fossilOrders);
			ui.card("Fossils", Fmt.num(coins), fossils.dig.digs + " excavations", Ui.GOLD, -1);
		}
		ui.button(tracker.paused ? "Resume tracker" : "Pause tracker", ">", this::togglePause);
		ui.button("Start a new session", confirmReset ? "CLICK AGAIN" : "RESET", () -> {
			if (confirmReset) resetTracker();
			confirmReset = !confirmReset;
		});

		ui.header("Panels");
		toggle(ui, "Commissions panel", data.hudEnabled, v -> data.hudEnabled = v);
		toggle(ui, "Tips on the panel", data.showTips, v -> data.showTips = v);
		toggle(ui, "Profit panel", data.profitPanel, v -> data.profitPanel = v);
		toggle(ui, "Fossil panel at the excavator", data.fossilProfit, v -> data.fossilProfit = v);
		stepper(ui, "Hide after", data.offDelaySeconds + "s", by -> data.offDelaySeconds = Math.clamp(data.offDelaySeconds + by * 5L, 0, 3600));

		ui.header("Commissions");
		toggle(ui, "Green overlay on finished ones", data.highlightCompleted, v -> data.highlightCompleted = v);
		stepper(ui, "HotM tier", data.hotmTier == 0 ? "not set" : String.valueOf(data.hotmTier), by -> data.hotmTier = Math.clamp(data.hotmTier + Integer.signum(by), 0, 10));
		stepper(ui, "Done today", String.valueOf(data.dailyCount), by -> {
			tracker.rollDay(System.currentTimeMillis());
			data.dailyCount = Math.clamp(data.dailyCount + by, 0, 1000);
		});
		stepper(ui, "XP goal", data.goalXp == 0 ? "off" : Fmt.num(data.goalXp), by -> data.goalXp = Math.clamp(data.goalXp + by * 5000L, 0, 10_000_000));
		stepper(ui, "Dwarven XP each", xp(data.dwarvenXp), by -> data.dwarvenXp = stepXp(data.dwarvenXp, by));
		stepper(ui, "Tunnels XP each", xp(data.tunnelXp), by -> data.tunnelXp = stepXp(data.tunnelXp, by));

		ui.header("Mineshafts");
		toggle(ui, "Highlight corpses", data.highlightCorpses, v -> data.highlightCorpses = v);
		toggle(ui, "Announce shaft type", data.announceShaft, v -> data.announceShaft = v);

		ui.header("Waypoints and routes");
		toggle(ui, "Waypoints", data.showWaypoints, v -> data.showWaypoints = v);
		stepper(ui, "Waypoints for each commission", String.valueOf(data.waypointsEach), by -> data.waypointsEach = Math.clamp(data.waypointsEach + Integer.signum(by), 1, 20));
		stepper(ui, "Route line height", String.format(Locale.US, "%.1f", data.lineHeight / 100.0), by -> data.lineHeight = Math.clamp(data.lineHeight + by * 10L, 10, 200));
		stepper(ui, "Route line width", String.valueOf(data.lineWidth), by -> data.lineWidth = Math.clamp(data.lineWidth + Integer.signum(by), 1, 30));
		toggle(ui, "Trip meter", data.showMeter, v -> data.showMeter = v);
		stepper(ui, "Trip meter height", data.meterHeight + "%", by -> data.meterHeight = Math.clamp(data.meterHeight + by * 2L, 5, 90));
		stepper(ui, "Trip meter size", data.meterScale + "%", by -> data.meterScale = Math.clamp(data.meterScale + by * 5L, 30, 200));
		if (navigator.isActive()) ui.button("Clear route to " + navigator.label(), "CLEAR", navigator::stop);

		ui.header("More");
		ui.button("Stop tracking chosen pet", pet.target().isEmpty() ? "none" : pet.target(), pet::clearTarget);
		ui.button("Forget past coins per hour", "CLEAR", () -> Rates.forget("mining"));
		ui.note("Right-click a commission in the Commissions menu for a route to it. /nav goes anywhere, like /nav onyx or /nav fred.");
		ui.note("The Commissions, Powders and Skills widgets have to be on in /widget. Hold Shift for bigger steps.");
		ui.note("A session goes on through mineshafts and ends when you go to another island. Prices follow the price source under General.");
	}

	private static String rate(double value) {
		return Hud.rate(value);
	}

	private static String xp(int value) {
		return value < 0 ? "auto" : Hud.number(value);
	}

	/** Going below zero returns to automatic. */
	private static int stepXp(int value, int step) {
		if (value < 0) return step > 0 ? 0 : -1;
		return Math.clamp(value + step * 50L, -1, 100_000);
	}
}
