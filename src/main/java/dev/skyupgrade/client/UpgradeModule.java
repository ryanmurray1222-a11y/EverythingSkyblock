package dev.skyupgrade.client;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.everythingsb.core.Keys;
import dev.everythingsb.core.Menu;
import dev.everythingsb.core.Module;
import dev.everythingsb.core.Page;
import dev.everythingsb.core.Ui;
import dev.everythingsb.util.Commands;
import dev.everythingsb.util.Fmt;
import dev.everythingsb.util.Market;
import dev.everythingsb.util.Stacks;
import dev.skyupgrade.core.Advisor;
import dev.skyupgrade.core.GameData;
import dev.skyupgrade.core.MenuReader;
import dev.skyupgrade.core.Player;
import dev.skyupgrade.core.Requirement;
import dev.skyupgrade.core.Route;
import dev.skyupgrade.core.SkillProfile;
import dev.skyupgrade.core.Slayer;
import dev.skyupgrade.core.Upgrade;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The Upgrades tab: reads the gear you own and ranks the next upgrades for each skill. This is SkyUpgrade, shown in the shared menu. */
public final class UpgradeModule implements Module {
	static final Logger LOGGER = LoggerFactory.getLogger("SkyUpgrade");
	private static final String PROFILE_MESSAGE = "Profile ID: ";
	private static final double[] BUDGETS = {Double.MAX_VALUE, 1e6, 1e7, 5e7, 1e8, 5e8, 1e9};
	private static final int MAX_SHOWN = 40;
	private static final long NEXT_MILLIS = 60_000;

	private int skillIndex;
	private Advisor.Sort sort = Advisor.Sort.VALUE;
	private int budgetIndex;
	private boolean showLocked;
	/** The one kind of upgrade to show, or null for all. */
	private Upgrade.Kind only;
	/** Whether to show the progression route instead of upgrades. */
	private boolean showRoute;
	/** The slayer tier to score, or 0 for the best one. */
	private int tier;

	private GameData usedData;
	private int usedVersion = -1;
	private List<Upgrade> upgrades = List.of();
	/** The player's best gear for this skill, which gains are measured against. */
	private String using = "";
	/** Bosses an hour, for slayer tabs. */
	private String estimate = "";
	private List<Route.Row> route = List.of();
	private Map<String, Integer> levels = Map.of();
	private int gearCount;
	private List<String> unread = List.of();
	private long drawnAt;
	private int ticks;

	@Override
	public String id() {
		return "upgrades";
	}

	@Override
	public String name() {
		return "Upgrades";
	}

	@Override
	public void init() {
		GearStore.load();
		GearScanner.register();
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) ->
				dispatcher.register(ClientCommands.literal("skyupgrade").executes(c -> open())));
	}

	private static int open() {
		Menu.open("Upgrades");
		return 1;
	}

	@Override
	public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {
		node.executes(c -> open());
	}

	@Override
	public void tick(Minecraft client) {
		while (Keys.UPGRADES.consumeClick()) open();
		if (++ticks % 100 == 0) DataService.updateAuctions();
	}

	@Override
	public void chat(Component message, boolean overlay) {
		String text = Stacks.clean(message.getString());
		if (!overlay && text.startsWith(PROFILE_MESSAGE)) GearStore.switchProfile(text.substring(PROFILE_MESSAGE.length()).trim());
	}

	@Override
	public void shutdown() {
		GearStore.save();
	}

	// ---- One line for trackers ----

	private static volatile String next = "";
	private static String nextSkill = "";
	private static long nextAt;

	/** The best value upgrade for a tab, such as "water". Worked out in the background, at most once a minute. */
	public static String next(String skill) {
		long now = System.currentTimeMillis();
		if (skill.equals(nextSkill) && now - nextAt < (next.isEmpty() ? 5000 : NEXT_MILLIS)) return next.isEmpty() ? "working it out" : next;
		if (!skill.equals(nextSkill)) next = "";
		nextSkill = skill;
		nextAt = now;
		GameData data = DataService.data();
		if (data == null) {
			DataService.refresh();
			return "loading prices";
		}
		GearScanner.scanInventory(Minecraft.getInstance());
		SkillProfile profile = DataService.skills().stream().filter(s -> s.id.equals(skill)).findFirst().orElse(null);
		if (profile == null) return "";
		Player player = GearStore.player().inferLevels(data);
		CompletableFuture.runAsync(() -> {
			List<Upgrade> found = new Advisor(data, profile).tier(0).advise(player, Advisor.Sort.VALUE, Double.MAX_VALUE, false, null).upgrades();
			if (!skill.equals(nextSkill)) return;
			next = found.stream().filter(Upgrade::hasPrice).findFirst()
					.map(u -> u.title() + ", " + Fmt.num(u.cost()) + " for +" + percent(u.gain())).orElse("nothing found, see /skyupgrade");
		}).exceptionally(e -> {
			LOGGER.warn("Could not work out the next upgrade", e);
			return null;
		});
		return next.isEmpty() ? "working it out" : next;
	}

	// ---- The tab ----

	@Override
	public List<Page> pages() {
		return List.of(new Page("Upgrades", this::page));
	}

	private void calculate() {
		List<SkillProfile> skills = DataService.skills();
		skillIndex = Math.min(skillIndex, skills.size() - 1);
		usedVersion = DataService.version();
		usedData = DataService.data();
		unread = MenuReader.unread(GearStore.profile().menus.keySet(), GearStore.profile().levels, GearStore.profile().attributes);
		upgrades = List.of();
		route = List.of();
		using = "";
		estimate = "";
		if (usedData == null) return;
		gearCount = (int) GearStore.allItems().stream().filter(item -> Advisor.isGear(usedData.items.get(item.id))).count();
		SkillProfile skill = skills.get(skillIndex);
		Player player = GearStore.player().inferLevels(usedData);
		levels = player.levels;
		Advisor.Result result = new Advisor(usedData, skill).tier(tier).advise(player, sort, BUDGETS[budgetIndex], showLocked, only);
		upgrades = result.upgrades();
		using = result.using();
		estimate = result.estimates().isEmpty() ? "" : describe(result.estimates().get(result.tier() - 1), skill.slayer);
		Route found = DataService.route(skill.id);
		route = new ArrayList<>();
		if (!result.estimates().isEmpty()) route.add(new Route.Row("Bosses an hour", "Estimated from your best gear", null, Double.NaN));
		for (Slayer.Estimate each : result.estimates()) {
			route.add(new Route.Row(String.format(Locale.ROOT, "Tier %d: about %.0f bosses, %s slayer XP", each.tier(), each.perHour(), Fmt.num(each.slayerXp(skill.slayer))),
					time(each.spawnSeconds()) + " to spawn, " + time(each.bossSeconds()) + " to kill" + (each.tooSlow() ? ". Too slow for the time limit" : ""),
					Route.Status.INFO, Double.NaN));
		}
		if (found != null) route.addAll(found.rows(usedData, player));
	}

	private void change(Runnable action) {
		action.run();
		calculate();
	}

	private Ui.Chip chip(String label, boolean on, Runnable action) {
		return new Ui.Chip(label, on, () -> change(action));
	}

	private void page(Ui ui) {
		// Searching the settings draws every page, and this one has none.
		if (ui.searching()) return;
		long now = System.currentTimeMillis();
		if (now - drawnAt > 1000) {
			GearScanner.scanInventory(Minecraft.getInstance());
			DataService.refresh();
			usedVersion = -1;
		}
		drawnAt = now;
		if (usedVersion != DataService.version()) calculate();

		List<SkillProfile> skills = DataService.skills();
		SkillProfile skill = skills.get(skillIndex);
		ui.header("Skill");
		List<Ui.Chip> groups = new ArrayList<>();
		for (String group : skills.stream().map(s -> s.group).distinct().toList()) {
			groups.add(chip(group, group.equals(skill.group), () -> {
				if (group.equals(skill.group)) return;
				for (int i = skills.size() - 1; i >= 0; i--) if (skills.get(i).group.equals(group)) skillIndex = i;
			}));
		}
		ui.chips(groups);
		List<Ui.Chip> tabs = new ArrayList<>();
		for (int i = 0; i < skills.size(); i++) {
			SkillProfile each = skills.get(i);
			int index = i;
			if (each.group.equals(skill.group)) tabs.add(chip(each.tab.isEmpty() ? each.name : each.tab, i == skillIndex, () -> skillIndex = index));
		}
		ui.chips(tabs);

		boolean routeShown = showRoute && !route.isEmpty();
		ui.header(skill.name);
		filters(ui, skill, routeShown);
		summary(ui, skill);
		if (routeShown) route(ui);
		else upgrades(ui, skill);
	}

	private void filters(Ui ui, SkillProfile skill, boolean routeShown) {
		List<Ui.Chip> chips = new ArrayList<>();
		if (!route.isEmpty()) chips.add(chip("View: " + (showRoute ? "route" : "upgrades"), showRoute, () -> showRoute = !showRoute));
		if (skill.slayer != null) {
			String chosen = tier == 0 ? "best" : String.valueOf(Math.min(tier, skill.slayer.tiers.size()));
			chips.add(chip("Tier: " + chosen, tier != 0, () -> tier = tier >= skill.slayer.tiers.size() ? 0 : tier + 1));
		}
		if (!routeShown) {
			String by = switch (sort) {
				case VALUE -> "best value";
				case GAIN -> "biggest gain";
				case PRICE -> "cheapest";
			};
			chips.add(chip("Sort: " + by, sort != Advisor.Sort.VALUE, () -> sort = Advisor.Sort.values()[(sort.ordinal() + 1) % Advisor.Sort.values().length]));
			chips.add(chip("Budget: " + (budgetIndex == 0 ? "any" : Fmt.num(BUDGETS[budgetIndex])), budgetIndex != 0, () -> budgetIndex = (budgetIndex + 1) % BUDGETS.length));
			String kind = only == null ? "all" : switch (only) {
				case GEAR -> "gear";
				case PET -> "pets";
				case ATTRIBUTE -> "attributes";
				case ACCESSORY -> "accessories";
			};
			chips.add(chip("Show: " + kind, only != null, () -> {
				Upgrade.Kind[] kinds = Upgrade.Kind.values();
				only = only == null ? kinds[0] : only.ordinal() + 1 < kinds.length ? kinds[only.ordinal() + 1] : null;
			}));
			chips.add(chip("Locked: " + (showLocked ? "shown" : "hidden"), showLocked, () -> showLocked = !showLocked));
		}
		chips.add(chip("Refresh", false, DataService::refresh));
		ui.chips(chips);
	}

	private void summary(Ui ui, SkillProfile skill) {
		String body = estimate.isEmpty() ? "" : estimate + ". ";
		if (!using.isEmpty()) body += "Using " + using + ". ";
		if (!skill.tips.isEmpty()) body += String.join(". ", skill.tips) + ".";
		ui.card("Your best setup here", gearCount + " gear read", body.isBlank() ? "No gear for this read yet." : body.trim(), Ui.ACCENT, -1);
		if (!DataService.status().isEmpty()) ui.card("Prices", "", DataService.status(), Ui.GOLD, -1);
		else if (!dev.everythingsb.util.Config.INSTANCE.auctionScan) ui.card("Prices", "", "Auction house prices are off under General, so auction items have no price.", Ui.GOLD, -1);
		if (!unread.isEmpty()) ui.card("Open these menus once", "", String.join(", ", unread), Ui.GOLD, -1);
	}

	private void upgrades(Ui ui, SkillProfile skill) {
		if (usedData == null) return;
		if (upgrades.isEmpty()) {
			ui.note(usedData.hasPrices() ? "Nothing to buy here. Try other filters, or this skill may not have gear." : "Prices are unavailable. Press Refresh to try again.");
			return;
		}
		double best = upgrades.stream().mapToDouble(Upgrade::gain).max().orElse(1);
		for (Upgrade upgrade : upgrades.subList(0, Math.min(MAX_SHOWN, upgrades.size()))) {
			String change = upgrade.change().asMap().entrySet().stream()
					.filter(entry -> Math.abs(entry.getValue()) > 0.001 && skill.uses(entry.getKey()))
					.map(UpgradeModule::stat).collect(Collectors.joining(", "));
			List<String> needs = new ArrayList<>();
			boolean locked = false;
			for (Requirement requirement : upgrade.requirements()) {
				Requirement.State state = requirement.check(levels);
				if (state == Requirement.State.MET) continue;
				locked |= state == Requirement.State.NOT_MET;
				needs.add(requirement.text());
			}
			String body = upgrade.detail() + (change.isEmpty() ? "" : ". " + change)
					+ (needs.isEmpty() ? "" : (locked ? ". Locked: needs " : ". Check that you have ") + String.join(", ", needs));
			ui.card(upgrade.title(), (upgrade.hasPrice() ? Fmt.num(upgrade.cost()) : "earned") + "  +" + percent(upgrade.gain()), body,
					locked ? Ui.RED : needs.isEmpty() ? Ui.GREEN : Ui.GOLD, (float) (upgrade.gain() / best),
					upgrade.buy().isEmpty() ? null : () -> find(upgrade.buy()));
		}
		if (upgrades.size() > MAX_SHOWN) ui.note(upgrades.size() - MAX_SHOWN + " more. Use the filters to narrow it down.");
		ui.note("Click an upgrade to find it on the bazaar, or on the auction house if it isn't sold there.");
		ui.note("Percentages compare setups and aren't exact. Most set bonuses and item abilities aren't counted.");
	}

	private static void find(String buy) {
		Minecraft.getInstance().gui.setScreen(null);
		if (!buy.startsWith("name:")) {
			Commands.find(buy);
			return;
		}
		String name = buy.substring(5), id = Market.idFor(name);
		if (bazaarhelper.BazaarData.product(id) != null) Commands.find(id);
		else Commands.leave("ahs " + name);
	}

	private void route(Ui ui) {
		for (Route.Row row : route) {
			if (row.heading()) {
				ui.header(row.title());
				if (!row.detail().isEmpty()) ui.note(row.detail());
				continue;
			}
			if (row.status() == Route.Status.INFO) {
				ui.note(row.detail().isEmpty() ? row.title() : row.title() + ". " + row.detail());
				continue;
			}
			String cost = Double.isNaN(row.cost()) ? "earned" : Fmt.num(row.cost());
			switch (row.status()) {
				case OWNED -> ui.card(row.title(), "OWNED", row.detail(), Ui.GREEN, -1);
				case REPLACED -> ui.card(row.title(), "PASSED", row.detail(), Ui.GREEN, -1);
				case NEXT -> ui.card(row.title(), cost + "  NEXT", row.detail(), Ui.GOLD, -1);
				case SKIP -> ui.card(row.title(), "SKIP", row.detail(), Ui.DIM, -1);
				default -> ui.card(row.title(), cost, row.detail(), Ui.LABEL, -1);
			}
		}
	}

	// ---- Text ----

	private static String describe(Slayer.Estimate now, Slayer slayer) {
		String text = String.format(Locale.ROOT, "Tier %d: about %.0f bosses and %s slayer XP an hour. %s to spawn with %s, %s to kill",
				now.tier(), now.perHour(), Fmt.num(now.slayerXp(slayer)), time(now.spawnSeconds()), now.mob().name, time(now.bossSeconds()));
		return now.tooSlow() ? text + ", which is too slow" : text;
	}

	private static String time(double seconds) {
		return seconds < 100 ? Math.round(seconds) + "s" : String.format(Locale.ROOT, "%.1f min", seconds / 60);
	}

	private static String stat(Map.Entry<String, Double> entry) {
		if (entry.getKey().equals("NO_SEA_CREATURES")) return entry.getValue() > 0 ? "blocks sea creatures" : "allows sea creatures";
		if (entry.getKey().equals("DEFENSE_TO_STRENGTH")) return Math.round(entry.getValue()) + "% of defense as strength";
		String name = entry.getKey().toLowerCase(Locale.ROOT).replace("trophy_fish_chance", "trophy_chance").replace('_', ' ');
		double amount = Math.round(entry.getValue() * 10) / 10.0;
		String number = amount == Math.rint(amount) ? String.valueOf((long) amount) : String.valueOf(amount);
		// "strength percent" reads better as "+15% strength".
		if (name.endsWith(" percent")) return (amount > 0 ? "+" : "") + number + "% " + name.substring(0, name.length() - 8);
		return (amount > 0 ? "+" : "") + number + " " + name;
	}

	private static String percent(double gain) {
		return String.format(Locale.ROOT, gain < 0.1 ? "%.1f%%" : "%.0f%%", gain * 100);
	}
}
