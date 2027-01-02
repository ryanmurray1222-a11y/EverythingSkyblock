package io.github.miningcomms;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import io.github.miningcomms.core.Advisor;
import io.github.miningcomms.core.Data;
import io.github.miningcomms.core.Tracker;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

final class Commands {
	private Commands() {
	}

	static void register(CommandDispatcher<FabricClientCommandSource> dispatcher, Tracker tracker, Navigator navigator, FossilTracker fossils, ProfitTracker profits) {
		Data data = tracker.data;
		LiteralArgumentBuilder<FabricClientCommandSource> root = literal("comms");
		root.executes(c -> reply(c, summary(tracker)));
		root.then(literal("menu").executes(c -> {
			dev.everythingsb.core.Menu.open("Mining");
			return 1;
		}));
		root.then(action("hud", c -> "HUD " + onOff(data.hudEnabled = !data.hudEnabled)));
		root.then(action("hidetips", c -> "Tips " + onOff(data.showTips = !data.showTips)));
		root.then(action("highlight", c -> "Completed commission highlight " + onOff(data.highlightCompleted = !data.highlightCompleted)));
		root.then(action("corpses", c -> "Corpse highlight " + onOff(data.highlightCorpses = !data.highlightCorpses)));
		root.then(action("shaft", c -> "Shaft announcement " + onOff(data.announceShaft = !data.announceShaft)));
		root.then(action("fossil", c -> "Fossil profit panel " + onOff(data.fossilProfit = !data.fossilProfit)));
		root.then(action("profit", c -> "Profit trackers " + onOff(data.profitPanel = !data.profitPanel)));
		root.then(action("profits", c -> profits.summary()));
		root.then(action("waypoints", c -> "Waypoints " + onOff(data.showWaypoints = !data.showWaypoints)));
		root.then(action("tips", c -> String.join("\n", Advisor.tips(tracker, System.currentTimeMillis()))));
		root.then(action("pause", c -> (tracker.paused = !tracker.paused) ? "Session paused" : "Session resumed"));
		root.then(action("stop", c -> {
			navigator.stop();
			return "Route cleared";
		}));
		root.then(action("reset", c -> {
			tracker.resetSession();
			fossils.dig.reset();
			profits.profits.reset();
			return "Session reset. Lifetime totals are kept.";
		}));
		root.then(number("hotm", 1, 10, n -> {
			data.hotmTier = n;
			return "HotM tier set to " + n;
		}));
		root.then(number("goal", 0, Integer.MAX_VALUE, n -> {
			data.goalXp = n;
			return n == 0 ? "Goal cleared" : "Goal set: " + Hud.number(n) + " XP to go";
		}));
		root.then(number("daily", 0, 1000, n -> {
			tracker.rollDay(System.currentTimeMillis());
			data.dailyCount = n;
			return "Commissions done today set to " + n;
		}));
		root.then(number("delay", 0, 3600, n -> {
			data.offDelaySeconds = n;
			return "Tracker turns off " + n + " seconds after you stop mining";
		}));
		root.then(literal("setxp")
				.then(number("dwarven", -1, 100_000, n -> {
					data.dwarvenXp = n;
					return n < 0 ? "Dwarven XP back to automatic" : "Dwarven commissions now count as " + n + " XP";
				}))
				.then(number("tunnels", -1, 100_000, n -> {
					data.tunnelXp = n;
					return n < 0 ? "Tunnels XP back to automatic" : "Tunnels commissions now count as " + n + " XP";
				})));
		dispatcher.register(root);
	}

	private static LiteralArgumentBuilder<FabricClientCommandSource> action(String name,
			Function<CommandContext<FabricClientCommandSource>, String> run) {
		return literal(name).executes(c -> reply(c, run.apply(c)));
	}

	private static LiteralArgumentBuilder<FabricClientCommandSource> number(String name, int min, int max,
			Function<Integer, String> run) {
		return literal(name).then(argument("value", IntegerArgumentType.integer(min, max))
				.executes(c -> reply(c, run.apply(IntegerArgumentType.getInteger(c, "value")))));
	}

	private static int reply(CommandContext<FabricClientCommandSource> context, String text) {
		context.getSource().sendFeedback(MiningModule.message(text));
		MiningModule.save();
		return 1;
	}

	private static String onOff(boolean on) {
		return on ? "on" : "off";
	}

	private static String summary(Tracker t) {
		return "Session: " + t.commissions + " commissions in " + Hud.duration(t.activeMillis())
				+ " (" + Hud.rate(t.perHour(t.commissions)) + "/h)"
				+ "\nHotM XP: ~" + Hud.number(t.totalXp()) + " (" + Hud.number(t.commissionXp) + " commissions, "
				+ Hud.number(t.corpseXp) + " corpses)"
				+ "\nXP per commission: ~" + Hud.number(Math.round(t.xpPerCommission()))
				+ "\nDaily bonus left: " + t.dailyBonusLeft(System.currentTimeMillis())
				+ "\nLifetime: " + Hud.number(t.data.lifetimeCommissions) + " commissions, ~"
				+ Hud.number(t.data.lifetimeXp) + " XP";
	}
}
