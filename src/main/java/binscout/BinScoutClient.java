package binscout;

import bazaarhelper.BazaarData;
import bazaarhelper.BazaarProduct;
import binscout.core.Bazaar;
import binscout.core.Coins;
import binscout.core.Config;
import binscout.core.Flips;
import binscout.core.SkyItem;
import binscout.core.Valuer;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileAttribute;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AfterInit;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import skysuite.SkySuite;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.ClickEvent.RunCommand;
import net.minecraft.network.chat.HoverEvent.ShowText;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

public class BinScoutClient implements ClientModInitializer {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final Path CONFIG_FILE = FabricLoader.getInstance().getConfigDir().resolve("binscout.json");
   private static Config config = new Config();
   private static CustomData lastData;
   private static long lastTime;
   private static int ticks;
   private static boolean lastShift;
   private static List<Component> lastLines = List.of();

   public void onInitializeClient() {
      loadConfig();
      ItemTooltipCallback.EVENT.register((ItemTooltipCallback)(stack, context, flag, lines) -> {
         if (config.tooltips) {
            lines.addAll(tooltip(stack));
         }
      });
      ClientTickEvents.END_CLIENT_TICK.register(BinScoutClient::tick);
      ScreenEvents.AFTER_INIT.register((AfterInit)(client, screen, width, height) -> addPanel(screen, width, height));
      LiveFlips.start(() -> config, flip -> onGameThread(() -> announce(flip)));
   }

   private static void tick(Minecraft client) {
      if (++ticks % 20 == 0 && client.player != null) {
         CustomData data = (CustomData)client.player.getInventory().getItem(8).get(DataComponents.CUSTOM_DATA);
         SkyItem item = data == null ? null : read(data);
         if (item != null && item.tag().equals("SKYBLOCK_MENU")) {
            LiveFlips.keepActive();
         }
      }
   }

   private static void addPanel(Screen screen, int width, int height) {
      if (config.panel && screen.getTitle().getString().contains("Auction") && !dev.everythingsb.features.ah.SearchModule.searching(screen)) {
         try {
            FlipPanel panel = FlipPanel.create(width, height);
            if (panel != null) {
               Screens.getWidgets(screen).add(panel);
            }
         } catch (LinkageError e) {
            config.panel = false;
            System.err.println("[BinScout] The flip table does not work on this Minecraft version: " + e);
         }
      }
   }

   private static void announce(Flips.BinFlip flip) {
      String command = "/viewauction " + flip.listing().uuid();
      MutableComponent button = Component.literal("[OPEN]")
         .withStyle(style -> style.withHoverEvent(new ShowText(Component.literal("Open this auction"))).withClickEvent(new RunCommand(command)));
      say(
         Component.empty()
            .append(row(name(flip), flip.listing().price(), flip.profit(), details(flip), command))
            .append(text("  ", ChatFormatting.GRAY))
            .append(button.withStyle(ChatFormatting.AQUA))
      );
   }

   static String name(Flips.BinFlip flip) {
      return (flip.listing().count() > 1 ? flip.listing().count() + "x " : "") + flip.listing().name();
   }

   static String details(Flips.BinFlip flip) {
      return "Buy for: "
         + Coins.format(flip.listing().price())
         + "\nSell for about: "
         + Coins.format(flip.sellFor() * flip.listing().count())
         + "\nProfit after fees: "
         + Coins.format(flip.profit())
         + "\nSales per day: "
         + (Double.isNaN(flip.salesPerDay()) ? "?" : String.format(Locale.ROOT, "%.1f", new Object[]{flip.salesPerDay()}))
         + "\nClick to open the auction. Check it before you buy.";
   }

   static String details(Flips.CraftFlip craft) {
      return craft.ingredients()
         + "\nSell for about: "
         + Coins.format(craft.sellFor())
         + "\nSales per day: "
         + String.format(Locale.ROOT, "%.1f", new Object[]{craft.salesPerDay()})
         + (craft.requirement().isBlank() ? "" : "\nNeeds: " + craft.requirement())
         + "\nClick to open the recipe.";
   }

   private static List<Component> tooltip(ItemStack stack) {
      CustomData data = (CustomData)stack.get(DataComponents.CUSTOM_DATA);
      if (data == null) {
         return List.of();
      }

      long now = System.currentTimeMillis();
      boolean shift = config.alwaysBreakdown || Minecraft.getInstance().hasShiftDown();
      if (shift == lastShift && data.equals(lastData) && now - lastTime < 500L) {
         return lastLines;
      }

      lastData = data;
      lastShift = shift;
      lastTime = now;
      lastLines = build(data, shift);
      return lastLines;
   }

   private static SkyItem read(CustomData data) {
      JsonElement json = (JsonElement)new Dynamic(NbtOps.INSTANCE, data.copyTag()).convert(JsonOps.INSTANCE).getValue();
      return json.isJsonObject() ? SkyItem.of(json.getAsJsonObject()) : null;
   }

   private static List<Component> build(CustomData data, boolean shift) {
      SkyItem item = read(data);
      if (item == null) {
         return List.of();
      }

      Prices.Snapshot prices = Prices.peek(item);
      List<Component> lines = new ArrayList();
      Bazaar.Price bazaar = prices.book().bazaar().get(item.tag());
      if (bazaar != null) {
         BazaarProduct product = BazaarData.product(item.tag());
         if (!config.bazaarPrices || product == null) {
            return List.of();
         }

         lines.add(bazaarLine("Bazaar buy", product.instantBuy()));
         lines.add(bazaarLine("Bazaar sell", product.instantSell()));
         return lines;
      } else {
         if (prices.asking() != null) {
            lines.add(line("Lowest BIN", prices.asking().lowest(), ChatFormatting.GOLD));
         }

         if (prices.average() != null) {
            lines.add(line(item.isPet() ? "3-day average (Lvl 1)" : "3-day average", prices.average(), ChatFormatting.AQUA));
         }

         Double base = Flips.basePrice(prices.asking(), prices.average());
         if (base != null) {
            Valuer.Estimate estimate = Valuer.estimate(item, base, prices.maxedPet(), prices.book(), config);
            MutableComponent total = line("Est. value", estimate.total(), ChatFormatting.GREEN);
            boolean upgraded = estimate.parts().size() > 1;
            if (prices.loading()) {
               total.append(text(" (loading...)", ChatFormatting.DARK_GRAY));
            } else if (upgraded && !shift) {
               total.append(text(" (hold Shift)", ChatFormatting.DARK_GRAY));
            }

            lines.add(total);
            if (upgraded && shift) {
               estimate.parts().forEach((name, coins) -> lines.add(line("  " + name, coins, ChatFormatting.YELLOW)));
            }
         }

         if (lines.isEmpty() && prices.loading()) {
            lines.add(Component.literal("Loading prices...").withStyle(ChatFormatting.DARK_GRAY));
         }

         return lines;
      }
   }

   private static Component bazaarLine(String label, double coins) {
      return coins > 0.0
         ? line(label, coins, ChatFormatting.GOLD)
         : Component.literal(label + ": ").withStyle(ChatFormatting.GRAY).append(Component.literal("no orders").withStyle(ChatFormatting.RED));
   }

   private static MutableComponent line(String label, double coins, ChatFormatting color) {
      return Component.literal(label + ": ").withStyle(ChatFormatting.GRAY).append(Component.literal(Coins.format(coins)).withStyle(color));
   }

   static Config config() {
      return config;
   }

   @SuppressWarnings({"unchecked", "rawtypes"})
   public static LiteralArgumentBuilder<FabricClientCommandSource> tree() {
      return (LiteralArgumentBuilder<FabricClientCommandSource>)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)ClientCommands.literal(
                                          "binscout"
                                       )
                                       .executes(context -> SkySuite.open(SkySuite.BINSCOUT)))
                                    .then(ClientCommands.literal("help").executes(BinScoutClient::help)))
                                 .then(ClientCommands.literal("flips").executes(context -> findFlips())))
                              .then(ClientCommands.literal("crafts").executes(context -> findCrafts())))
                           .then(ClientCommands.literal("tooltips").executes(context -> {
                              config.tooltips = !config.tooltips;
                              saveConfig();
                              return reply(context, "Price tooltips are now " + (config.tooltips ? "on" : "off") + ".");
                           })))
                        .then(ClientCommands.literal("bazaar").executes(context -> {
                           config.bazaarPrices = !config.bazaarPrices;
                           saveConfig();
                           return reply(context, "Bazaar item prices are now " + (config.bazaarPrices ? "on" : "off") + ".");
                        })))
                     .then(ClientCommands.literal("panel").executes(context -> {
                        config.panel = !config.panel;
                        saveConfig();
                        return reply(context, "The Auction House flip table is now " + (config.panel ? "on" : "off") + ". Reopen the menu to see the change.");
                     })))
                  .then(ClientCommands.literal("alerts").executes(context -> {
                     config.alerts = !config.alerts;
                     saveConfig();
                     return reply(context, "Flip alerts are now " + (config.alerts ? "on" : "off") + ".");
                  })))
               .then(
                  ClientCommands.literal("breakdown")
                     .executes(
                        context -> {
                           config.alwaysBreakdown = !config.alwaysBreakdown;
                           saveConfig();
                           return reply(
                              context,
                              config.alwaysBreakdown ? "The value breakdown now always shows." : "The value breakdown now shows only while you hold Shift."
                           );
                        }
                     )
               ))
            .then(
               ClientCommands.literal("fullprice")
                  .executes(
                     context -> {
                        config.countUpgradesInFull = !config.countUpgradesInFull;
                        saveConfig();
                        return reply(
                           context,
                           config.countUpgradesInFull
                              ? "Upgrades now count at their full current price."
                              : "Upgrades now count at the resale percentages in binscout.json."
                        );
                     }
                  )
            ))
         .then(
            ((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)ClientCommands.literal("set")
                           .then(setting("minprofit", value -> config.minProfit = value)))
                        .then(setting("alertprofit", value -> config.alertProfit = value)))
                     .then(setting("budget", value -> config.budget = value)))
                  .then(setting("margin", value -> config.minMargin = value)))
               .then(setting("sales", value -> config.minSalesPerDay = value))
         );
   }

   private static LiteralArgumentBuilder<FabricClientCommandSource> setting(String name, Consumer<Double> setter) {
      return (LiteralArgumentBuilder<FabricClientCommandSource>)ClientCommands.literal(name)
         .then(ClientCommands.argument("amount", StringArgumentType.word()).executes(context -> {
            String text = StringArgumentType.getString(context, "amount");

            try {
               setter.accept(Coins.parse(text));
            } catch (NumberFormatException e) {
               return reply(context, "\"" + text + "\" is not an amount. Try something like 500k or 1.5m.");
            }

            saveConfig();
            return reply(context, "Set " + name + " to " + text + ".");
         }));
   }

   private static int help(CommandContext<FabricClientCommandSource> context) {
      reply(context, "Type /suite binscout for the settings menu.");
      reply(context, "/suite binscout flips - underpriced BINs");
      reply(context, "/suite binscout crafts - items worth more than their ingredients");
      reply(context, "/suite binscout panel - turn the Auction House flip table on or off");
      reply(context, "/suite binscout alerts - turn flip messages in chat on or off");
      reply(context, "/suite binscout set alertprofit " + Coins.format(config.alertProfit) + " - smallest profit for a chat message");
      reply(context, "/suite binscout tooltips - turn item prices on or off");
      reply(context, "/suite binscout bazaar - also show prices on Bazaar items");
      reply(context, "/suite binscout breakdown - always show what each upgrade adds");
      reply(context, "/suite binscout fullprice - count upgrades at full price or resale value");
      reply(context, "/suite binscout set minprofit " + Coins.format(config.minProfit) + " - smallest profit to show");
      reply(context, "/suite binscout set budget " + Coins.format(config.budget) + " - most to spend on one flip (0 = no limit)");
      reply(context, "/suite binscout set margin " + Coins.format(config.minMargin) + " - smallest profit in percent");
      return reply(context, "/suite binscout set sales " + Coins.format(config.minSalesPerDay) + " - fewest sales per day");
   }

   static int findFlips() {
      boolean started = Prices.search(() -> Prices.binFlips(config), (flips, error) -> onGameThread(() -> {
         if (!failed(error)) {
            if (flips.isEmpty()) {
               say(text("No BIN flips match your settings right now.", ChatFormatting.GRAY));
            }

            for (Flips.BinFlip flip : flips) {
               say(row(name(flip), flip.listing().price(), flip.profit(), details(flip), "/viewauction " + flip.listing().uuid()));
            }

            if (!flips.isEmpty() && config.estimateFromListings) {
               say(text("Some averages are estimates from what is for sale", ChatFormatting.DARK_GRAY));
            }
         }
      }));
      say(text(started ? "Scanning the Auction House, this can take a minute..." : "A search is already running.", ChatFormatting.GRAY));
      return 1;
   }

   static int findCrafts() {
      boolean started = Prices.search(() -> Prices.craftFlips(config), (crafts, error) -> onGameThread(() -> {
         if (!failed(error)) {
            if (crafts.isEmpty()) {
               say(text("No craft flips match your settings right now. This only knows sales the mod has seen while you play, so it gets better with time.", ChatFormatting.GRAY));
            }

            for (Flips.CraftFlip craft : crafts) {
               say(row(craft.name(), craft.cost(), craft.profit(), details(craft), "/viewrecipe " + craft.itemId()));
            }

         }
      }));
      say(text(started ? "Looking for craft flips..." : "A search is already running.", ChatFormatting.GRAY));
      return 1;
   }

   private static Component row(String name, double cost, double profit, String details, String command) {
      MutableComponent row = text(name, ChatFormatting.YELLOW)
         .append(text("  " + Coins.format(cost), ChatFormatting.GOLD))
         .append(text("  +" + Coins.format(profit), ChatFormatting.GREEN))
         .append(text(String.format(Locale.ROOT, " (%.0f%%)", new Object[]{profit / cost * 100.0}), ChatFormatting.DARK_GREEN));
      return row.withStyle(style -> style.withHoverEvent(new ShowText(Component.literal(details))).withClickEvent(new RunCommand(command)));
   }

   private static boolean failed(String error) {
      if (error == null) {
         return false;
      }

      say(text("Search failed: " + error, ChatFormatting.RED));
      return true;
   }

   private static void onGameThread(Runnable task) {
      Minecraft.getInstance().execute(task);
   }

   private static void say(Component message) {
      Minecraft client = Minecraft.getInstance();
      if (client.player != null) {
         client.player.sendSystemMessage(prefix().append(message));
      }
   }

   private static int reply(CommandContext<FabricClientCommandSource> context, String message) {
      ((FabricClientCommandSource)context.getSource()).sendFeedback(prefix().append(text(message, ChatFormatting.GRAY)));
      return 1;
   }

   private static MutableComponent prefix() {
      return Component.empty().append(text("[BinScout] ", ChatFormatting.DARK_AQUA));
   }

   private static MutableComponent text(String text, ChatFormatting color) {
      return Component.literal(text).withStyle(color);
   }

   private static void loadConfig() {
      if (!Files.exists(CONFIG_FILE, new LinkOption[0])) {
         saveConfig();
      } else {
         try {
            Config loaded = (Config)GSON.fromJson(Files.readString(CONFIG_FILE), Config.class);
            if (loaded != null) {
               config = loaded;
            }
         } catch (IOException | RuntimeException e) {
            System.err.println("[BinScout] Could not read binscout.json, using default settings: " + e.getMessage());
         }
      }
   }

   static void saveConfig() {
      try {
         Files.createDirectories(CONFIG_FILE.getParent(), new FileAttribute[0]);
         Files.writeString(CONFIG_FILE, GSON.toJson(config), new OpenOption[0]);
      } catch (IOException e) {
         System.err.println("[BinScout] Could not save settings: " + e.getMessage());
      }
   }
}
