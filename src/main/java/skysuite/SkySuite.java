package skysuite;

import bazaarhelper.BazaarHelper;
import bazaarhelper.BazaarTab;
import bazaarhelper.FlipCommand;
import binscout.BinScoutClient;
import binscout.BinScoutTab;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Starts both parts and owns the one command, /suite. */
public final class SkySuite implements ClientModInitializer {
   public static final int BAZAAR = 0;
   public static final int BINSCOUT = 1;
   private static List<Tab> tabs = List.of();
   private static int lastTab;
   private static int requested = -1;

   @Override
   public void onInitializeClient() {
      new BazaarHelper().onInitializeClient();
      new BinScoutClient().onInitializeClient();
      tabs = List.of(new BazaarTab(), new BinScoutTab());
      ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> dispatcher.register(command()));
      ClientTickEvents.END_CLIENT_TICK.register(SkySuite::tick);
   }

   static LiteralArgumentBuilder<FabricClientCommandSource> command() {
      return ClientCommands.literal("suite")
         .executes(context -> open(lastTab))
         .then(ClientCommands.literal("help").executes(context -> help(context.getSource())))
         .then(FlipCommand.tree())
         .then(BinScoutClient.tree());
   }

   /** Opens the settings on the next tick, because the chat closes itself after a command. */
   public static int open(int tab) {
      requested = tab;
      return 1;
   }

   public static void show(int tab) {
      lastTab = tab;
      Minecraft.getInstance().gui.setScreen(new SuiteScreen(tabs, tab));
   }

   static void remember(int tab) {
      lastTab = tab;
   }

   private static void tick(Minecraft client) {
      if (requested >= 0) {
         int tab = requested;
         requested = -1;
         show(tab);
      }
   }

   private static int help(FabricClientCommandSource source) {
      for (String line : List.of(
         "/suite - open the settings",
         "/suite bazaar help - bazaar flips, orders and prices",
         "/suite binscout help - auction prices and flips"
      )) {
         source.sendFeedback(Component.literal(line).withStyle(ChatFormatting.GOLD));
      }

      return 1;
   }
}
