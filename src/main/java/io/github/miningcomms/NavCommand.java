package io.github.miningcomms;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import io.github.miningcomms.core.Places;
import io.github.miningcomms.core.Routes.Point;
import java.util.List;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/** /nav, which starts a route to an NPC, a resource or coordinates. */
final class NavCommand {
	private static final int MAX_NAMES = 8;

	private NavCommand() {
	}

	static void register(CommandDispatcher<FabricClientCommandSource> dispatcher, Navigator navigator) {
		dispatcher.register(literal("nav")
				.executes(c -> reply(c, "Use /nav <NPC, ore, crop or mob>, /nav <x> <y> <z>, or /nav stop."))
				.then(literal("stop").executes(c -> {
					navigator.stop();
					return reply(c, "Route cleared.");
				}))
				.then(argument("where", StringArgumentType.greedyString())
						.suggests((c, builder) -> {
							navigator.places().suggest(builder.getRemaining(), navigator.island()).forEach(builder::suggest);
							return builder.buildFuture();
						})
						.executes(c -> reply(c, go(StringArgumentType.getString(c, "where"), navigator)))));
	}

	static String go(String where, Navigator navigator) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) return "Join a world first.";
		Point point = Places.coordinates(where);
		if (point != null) return navigator.goToPoint(point, player);

		Places.Match match = navigator.places().find(where, navigator.island());
		if (!match.spots().isEmpty()) return navigator.goToSpot(match.spots(), player);
		List<String> names = match.unsure();
		if (names.isEmpty()) return "I don't know anywhere called \"" + where + "\". You can use coordinates instead.";
		String list = String.join(", ", names.subList(0, Math.min(MAX_NAMES, names.size())));
		return "Which one? " + list + (names.size() > MAX_NAMES ? ", and " + (names.size() - MAX_NAMES) + " more." : "");
	}

	private static int reply(CommandContext<FabricClientCommandSource> context, String text) {
		context.getSource().sendFeedback(MiningModule.message(text));
		return 1;
	}
}
