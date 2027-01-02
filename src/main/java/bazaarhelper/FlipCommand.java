package bazaarhelper;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.List;
import java.util.Locale;
import java.util.Map.Entry;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import skysuite.SkySuite;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ClickEvent.SuggestCommand;

public final class FlipCommand {
   private static final int LIST_SIZE = 10;

   private FlipCommand() {
   }

   @SuppressWarnings({"unchecked", "rawtypes"})
   public static LiteralArgumentBuilder<FabricClientCommandSource> tree() {
      return ((LiteralArgumentBuilder<FabricClientCommandSource>)
         (LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)ClientCommands.literal(
                                                                              "bazaar"
                                                                           )
                                                                           .executes(var0x -> SkySuite.open(SkySuite.BAZAAR)))
                                                                        .then(ClientCommands.literal("help").executes(FlipCommand::help)))
                                                                     .then(ClientCommands.literal("hud").executes(var0x -> {
                                                                        Config.get().showFlips = !Config.get().showFlips;
                                                                        return saved(var0x, "On-screen flips " + onOff(Config.get().showFlips));
                                                                     })))
                                                                  .then(ClientCommands.literal("everywhere").executes(var0x -> {
                                                                     Config.get().showFlipsEverywhere = !Config.get().showFlipsEverywhere;
                                                                     return saved(
                                                                        var0x,
                                                                        Config.get().showFlipsEverywhere
                                                                           ? "Showing flips everywhere"
                                                                           : "Showing flips only at the bazaar"
                                                                     );
                                                                  })))
                                                               .then(
                                                                  ClientCommands.literal("radius")
                                                                     .then(
                                                                        ClientCommands.argument("blocks", DoubleArgumentType.doubleArg(1.0, 50.0))
                                                                           .executes(var0x -> {
                                                                              Config.get().npcRadius = DoubleArgumentType.getDouble(var0x, "blocks");
                                                                              return saved(
                                                                                 var0x,
                                                                                 "Showing flips within " + Config.get().npcRadius + " blocks of a Bazaar NPC"
                                                                              );
                                                                           })
                                                                     )
                                                               ))
                                                            .then(ClientCommands.literal("tooltip").executes(var0x -> {
                                                               Config.get().showTooltips = !Config.get().showTooltips;
                                                               return saved(var0x, "Tooltip prices " + onOff(Config.get().showTooltips));
                                                            })))
                                                         .then(ClientCommands.literal("crafts").executes(var0x -> crafts(output(var0x)))))
                                                      .then(ClientCommands.literal("crafttable").executes(var0x -> {
                                                         Config.get().showCrafts = !Config.get().showCrafts;
                                                         return saved(var0x, "Craft flip table " + onOff(Config.get().showCrafts));
                                                      })))
                                                   .then(
                                                      ((LiteralArgumentBuilder)ClientCommands.literal("craftbuy")
                                                            .then(ClientCommands.literal("instant").executes(var0x -> setCraftBuy(var0x, true))))
                                                         .then(ClientCommands.literal("order").executes(var0x -> setCraftBuy(var0x, false)))
                                                   ))
                                                .then(((LiteralArgumentBuilder)ClientCommands.literal("alerts").executes(var0x -> {
                                                   Config.get().alerts = !Config.get().alerts;
                                                   return saved(var0x, "Flip alerts " + onOff(Config.get().alerts));
                                                })).then(ClientCommands.argument("coinsPerHour", StringArgumentType.word()).executes(FlipCommand::alertLevel))))
                                             .then(
                                                ((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)ClientCommands.literal("limit")
                                                            .executes(var0x -> limit(output(var0x))))
                                                         .then(
                                                            ClientCommands.literal("set")
                                                               .then(
                                                                  ClientCommands.argument("coins", StringArgumentType.word()).executes(FlipCommand::setLimit)
                                                               )
                                                         ))
                                                      .then(
                                                         ClientCommands.literal("gap")
                                                            .then(ClientCommands.argument("pixels", IntegerArgumentType.integer(0, 200)).executes(var0x -> {
                                                               Config.get().limitGap = IntegerArgumentType.getInteger(var0x, "pixels");
                                                               return saved(var0x, "Limit text is now " + Config.get().limitGap + " above the bazaar menu");
                                                            }))
                                                      ))
                                                   .then(ClientCommands.literal("toggle").executes(var0x -> {
                                                      Config.get().showLimit = !Config.get().showLimit;
                                                      return saved(var0x, "Daily limit tracker " + onOff(Config.get().showLimit));
                                                   }))
                                             ))
                                          .then(ClientCommands.literal("maxbuy").executes(var0x -> {
                                             Config.get().showMaxBuy = !Config.get().showMaxBuy;
                                             return saved(var0x, "MAX button " + onOff(Config.get().showMaxBuy));
                                          })))
                                       .then(ClientCommands.literal("orders").executes(var0x -> orders(output(var0x)))))
                                    .then(ClientCommands.literal("overlay").executes(var0x -> {
                                       Config.get().showOrderOverlay = !Config.get().showOrderOverlay;
                                       return saved(var0x, "Order colors " + onOff(Config.get().showOrderOverlay));
                                    })))
                                 .then(ClientCommands.literal("orderalerts").executes(var0x -> {
                                    Config.get().orderAlerts = !Config.get().orderAlerts;
                                    return saved(var0x, "Order alerts " + onOff(Config.get().orderAlerts));
                                 })))
                              .then(
                                 ((LiteralArgumentBuilder)ClientCommands.literal("profit").executes(var0x -> profit(output(var0x))))
                                    .then(ClientCommands.literal("reset").executes(var0x -> {
                                       BazaarHelper.profits().resetSession();
                                       return reply(var0x, "Session profit reset");
                                    }))
                              ))
                           .then(
                              ClientCommands.literal("budget").then(ClientCommands.argument("coins", StringArgumentType.word()).executes(FlipCommand::budget))
                           ))
                        .then(
                           ClientCommands.literal("tax").then(ClientCommands.argument("percent", DoubleArgumentType.doubleArg(0.0, 10.0)).executes(var0x -> {
                              Config.get().taxPercent = DoubleArgumentType.getDouble(var0x, "percent");
                              return saved(var0x, "Bazaar tax set to " + Config.get().taxPercent + "%");
                           }))
                        ))
                     .then(
                        ClientCommands.literal("margin")
                           .then(
                              ClientCommands.argument("min", DoubleArgumentType.doubleArg(0.0))
                                 .then(ClientCommands.argument("max", DoubleArgumentType.doubleArg(0.0)).executes(var0x -> {
                                    Config.get().minMarginPercent = DoubleArgumentType.getDouble(var0x, "min");
                                    Config.get().maxMarginPercent = DoubleArgumentType.getDouble(var0x, "max");
                                    return saved(var0x, "Showing margins from " + Config.get().minMarginPercent + "% to " + Config.get().maxMarginPercent + "%");
                                 }))
                           )
                     ))
                  .then(ClientCommands.literal("volume").then(ClientCommands.argument("perHour", DoubleArgumentType.doubleArg(0.0)).executes(var0x -> {
                     Config.get().minUnitsPerHour = DoubleArgumentType.getDouble(var0x, "perHour");
                     return saved(var0x, "Only showing items that trade at least " + Config.get().minUnitsPerHour + " per hour");
                  }))))
               .then(ClientCommands.literal("rows").then(ClientCommands.argument("count", IntegerArgumentType.integer(1, 20)).executes(var0x -> {
                  Config.get().flipRows = IntegerArgumentType.getInteger(var0x, "count");
                  return saved(var0x, "Showing " + Config.get().flipRows + " flips on screen");
               }))))
            .then(
               ClientCommands.literal("move")
                  .then(
                     ClientCommands.argument("x", IntegerArgumentType.integer(0))
                        .then(ClientCommands.argument("y", IntegerArgumentType.integer(0)).executes(var0x -> {
                           Config.get().hudX = IntegerArgumentType.getInteger(var0x, "x");
                           Config.get().hudY = IntegerArgumentType.getInteger(var0x, "y");
                           return saved(var0x, "Moved the flip list");
                        }))
                  )
            )
      )
         .then(ClientCommands.literal("npc").executes(var0x -> npc(output(var0x))))
         .then(ClientCommands.literal("list").executes(var0x -> list(output(var0x))));
   }

   private static Consumer<Component> output(CommandContext<FabricClientCommandSource> var0) {
      return var0.getSource()::sendFeedback;
   }

   static int list(Consumer<Component> var0) {
      List<Flip> var1 = BazaarData.flips();
      if (var1.isEmpty()) {
         return reply(
            var0,
            BazaarData.isFresh() ? "No flips match your settings. Try /suite bazaar help to loosen them." : "No prices yet. Join SkyBlock and wait a few seconds."
         );
      }

      reply(var0, "Top flips (click one to search it, then press Enter):");

      for (Flip var3 : var1.subList(0, Math.min(10, var1.size()))) {
         String var4 = String.format(
            Locale.US,
            " order %s, offer %s, +%s each (%.1f%%), %,.0f/hour",
            new Object[]{Coins.full(var3.buyAt()), Coins.full(var3.sellAt()), Coins.full(var3.profitEach()), var3.margin(), var3.unitsPerHour()}
         );
         var0.accept(clickable(var3.id(), var4));
      }

      return 1;
   }

   static int npc(Consumer<Component> out) {
      List<Flip> flips = NpcFlips.find(Config.get());
      if (flips.isEmpty()) {
         return reply(out, BazaarData.isFresh() ? "Nothing on the bazaar sells for more to an NPC right now." : "No prices yet. Join SkyBlock and wait a few seconds.");
      }

      reply(out, "Top NPC flips: buy order on the bazaar, sell to any NPC (click one to search it, then press Enter):");

      for (Flip flip : flips.subList(0, Math.min(10, flips.size()))) {
         out.accept(clickable(flip.id(), String.format(Locale.US, " order %s, NPC pays %s, +%s each (%.1f%%), up to %s/hour",
            Coins.full(flip.buyAt()), Coins.full(flip.sellAt()), Coins.full(flip.profitEach()), flip.margin(), Coins.compact(flip.coinsPerHour()))));
      }

      return 1;
   }

   static int crafts(Consumer<Component> var0) {
      List<CraftFlip> var1 = BazaarData.crafts();
      if (var1.isEmpty()) {
         return reply(
            var0,
            BazaarData.isFresh()
               ? "No craft flips match your settings. Try /suite bazaar help to loosen them."
               : "No prices yet. Join SkyBlock and wait a few seconds."
         );
      }

      reply(var0, "Top craft flips (click one to search it, then press Enter):");

      for (CraftFlip var3 : var1.subList(0, Math.min(10, var1.size()))) {
         Flip var4 = var3.flip();
         String var5 = (String)var3.recipe()
            .ingredients()
            .entrySet()
            .stream()
            .map(var0x -> var0x.getValue() + "x " + BazaarData.displayName((String)var0x.getKey()))
            .collect(Collectors.joining(" + "));
         if (var3.recipe().via() != null) {
            var5 = var5 + ", then open " + var3.recipe().via();
         }

         String var6 = var3.recipe().count() > 1 ? " (makes " + var3.recipe().count() + ")" : "";
         String var7 = var3.recipe().requires() == null ? "" : ", needs " + var3.recipe().requires();
         String var8 = String.format(
            Locale.US,
            " from %s%s: cost %s, offer %s, +%s each (%.1f%%)%s",
            new Object[]{var5, var6, Coins.full(var4.buyAt()), Coins.full(var4.sellAt()), Coins.full(var4.profitEach()), var4.margin(), var7}
         );
         var0.accept(clickable(var4.id(), var8));
      }

      return 1;
   }

   static int profit(Consumer<Component> var0) {
      ProfitTracker var1 = BazaarHelper.profits();
      if (var1.sales() == 0) {
         return reply(var0, "No flips sold yet this session.");
      }

      reply(var0, "Session profit: " + Coins.signed(var1.profit()) + " from " + var1.sales() + " sales" + (var1.perHour() == 0.0 ? "" : ", " + "about " + Coins.signed(var1.perHour()) + " per hour"));
      var1.profitByItem()
         .entrySet()
         .stream()
         .sorted(Entry.<String, Double>comparingByValue().reversed())
         .limit(10L)
         .forEach(
            var1x -> var0.accept(Component.literal((String)var1x.getKey() + ": " + Coins.signed((Double)var1x.getValue())).withStyle(ChatFormatting.GRAY))
         );
      return 1;
   }

   static int limit(Consumer<Component> var0) {
      long var1 = System.currentTimeMillis();
      double var3 = BazaarHelper.limit().used(var1);
      return reply(
         var0,
         "Used about "
            + Coins.compact(var3)
            + " of "
            + Coins.compact(1.5E10)
            + " today, "
            + Coins.compact(Math.max(0.0, 1.5E10 - var3))
            + " left. Resets in "
            + DailyLimit.untilReset(var1)
            + "."
      );
   }

   private static int setLimit(CommandContext<FabricClientCommandSource> var0) {
      double var1 = Coins.parse(StringArgumentType.getString(var0, "coins"));
      if (var1 < 0.0) {
         return badAmount(var0);
      }

      BazaarHelper.limit().set(var1, System.currentTimeMillis());
      return limit(output(var0));
   }

   static int orders(Consumer<Component> var0) {
      List<OrderTracker.Order> var1 = BazaarHelper.orders().orders();
      if (var1.isEmpty()) {
         return reply(var0, "No orders known. Open Manage Orders in the bazaar once to load them.");
      }

      long var2 = Math.max(0L, (System.currentTimeMillis() - BazaarData.pricesFrom()) / 1000L);
      reply(var0, BazaarData.isFresh() ? "Your bazaar orders (Hypixel's prices are " + var2 + " seconds old):" : "Your bazaar orders (no recent prices):");

      for (OrderTracker.Order var5 : var1) {
         String var10000;
         if (var5.done) {
            var10000 = "filled or expired";
         } else {
            switch (var5.state) {
               case BEST:
                  var10000 = "best price";
                  break;
               case MATCHED:
                  var10000 = "matched";
                  break;
               case OUTDATED:
                  var10000 = "outdated, best is " + Coins.full(var5.best);
                  break;
               default:
                  throw new MatchException(null, null);
            }
         }

         String var6 = var10000;
         ChatFormatting var7 = !var5.done && var5.state != OrderTracker.State.BEST
            ? (var5.state == OrderTracker.State.MATCHED ? ChatFormatting.YELLOW : ChatFormatting.RED)
            : ChatFormatting.GREEN;
         var0.accept(Component.literal(describe(var5) + ": ").withStyle(ChatFormatting.GRAY).append(Component.literal(var6).withStyle(var7)));
      }

      return 1;
   }

   static Component orderMessage(OrderTracker.Order var0) {
      boolean var1 = var0.state == OrderTracker.State.OUTDATED;
      String var2 = var1
         ? String.format(Locale.US, " %s at %s. The best is now %s.", new Object[]{kind(var0), Coins.full(var0.price), Coins.full(var0.best)})
         : String.format(Locale.US, " %s at %s. Someone else has the same price.", new Object[]{kind(var0), Coins.full(var0.price)});
      return Component.literal(var1 ? "Order outdated: " : "Order matched: ")
         .withStyle(var1 ? ChatFormatting.RED : ChatFormatting.YELLOW)
         .append(clickable(var0.id, var2));
   }

   static Component filledMessage(OrderTracker.Order var0) {
      String var1 = String.format(Locale.US, " %s for %,d.", new Object[]{kind(var0), var0.amount});
      BazaarProduct var2 = var0.id == null ? null : BazaarData.product(var0.id);
      if (var0.buy && var2 != null && var2.instantBuy() > 0.0) {
         var1 = var1 + " Sell offers start at " + Coins.full(var2.instantBuy()) + ".";
      }

      Object var3 = var0.id == null ? Component.literal(var0.item + var1).withStyle(ChatFormatting.GRAY) : clickable(var0.id, var1);
      return Component.literal("Order filled: ").withStyle(ChatFormatting.GREEN).append((Component)var3);
   }

   private static String kind(OrderTracker.Order var0) {
      return var0.buy ? "buy order" : "sell offer";
   }

   private static String describe(OrderTracker.Order var0) {
      return String.format(Locale.US, "%s, %,dx %s at %s", new Object[]{var0.buy ? "Buy" : "Sell", var0.amount, var0.item, Coins.full(var0.price)})
         + (var0.tolerance > 0.0 ? " (rounded)" : "");
   }

   private static int alertLevel(CommandContext<FabricClientCommandSource> var0) {
      double var1 = Coins.parse(StringArgumentType.getString(var0, "coinsPerHour"));
      if (var1 < 0.0) {
         return badAmount(var0);
      }

      Config.get().alerts = true;
      Config.get().alertCoinsPerHour = var1;
      return saved(var0, "Alerting when a flip reaches " + Coins.compact(var1) + " max/hour");
   }

   private static int setCraftBuy(CommandContext<FabricClientCommandSource> var0, boolean var1) {
      Config.get().craftInstantBuy = var1;
      return saved(var0, var1 ? "Craft costs now use instant buy prices" : "Craft costs now use buy order prices");
   }

   static Component alertMessage(FlipAlerts.Alert var0) {
      Flip var1 = var0.flip();
      return Component.literal(var0.craft() ? "Good craft flip: " : "Good flip: ")
         .withStyle(ChatFormatting.GOLD)
         .append(
            clickable(
               var1.id(),
               String.format(
                  Locale.US,
                  " +%s each (%.1f%%), up to %s/hour",
                  new Object[]{Coins.compact(var1.profitEach()), var1.margin(), Coins.compact(var1.coinsPerHour())}
               )
            )
         );
   }

   private static Component clickable(String var0, String var1) {
      String var2 = BazaarData.displayName(var0);
      String var3 = var0.startsWith("ENCHANTMENT_") ? var2.replaceFirst(" \\d+$", "") : var2;
      return Component.literal(var2)
         .withStyle(ChatFormatting.GREEN)
         .append(Component.literal(var1).withStyle(ChatFormatting.GRAY))
         .withStyle(var1x -> var1x.withClickEvent(new SuggestCommand("/bz " + var3)));
   }

   private static int help(CommandContext<FabricClientCommandSource> var0) {
      reply(var0, "/suite bazaar list - list the top flips in chat");
      reply(var0, "/suite bazaar crafts - list the top craft flips with their materials");
      reply(var0, "/suite bazaar npc - bazaar items an NPC pays more for");
      reply(var0, "/suite bazaar profit - what you made this session (add reset to clear it)");
      reply(var0, "/suite bazaar limit - how much of the daily bazaar limit you've used");
      reply(var0, "/suite bazaar limit set 2b - correct the total (toggle hides the tracker)");
      reply(var0, "/suite bazaar limit gap 31 - how far above the menu the limit text sits");
      reply(var0, "/suite bazaar maxbuy - show or hide the MAX button in the buy order menu");
      reply(var0, "/suite bazaar orders - your orders and whether they're still the best price");
      reply(var0, "/suite bazaar overlay - show or hide the colors in the orders menu");
      reply(var0, "/suite bazaar orderalerts - turn order alerts on or off");
      reply(var0, "/suite bazaar alerts - turn good flip alerts on or off");
      reply(var0, "/suite bazaar alerts 20m - alert when max/hour reaches this");
      reply(var0, "/suite bazaar craftbuy instant (or order) - how to price craft materials");
      reply(var0, "/suite bazaar crafttable - show or hide the craft flip table");
      reply(var0, "/suite bazaar hud - show or hide the on-screen list");
      reply(var0, "/suite bazaar radius 5 - how close to a Bazaar NPC to show the list");
      reply(var0, "/suite bazaar everywhere - show the list everywhere, or only at the bazaar");
      reply(var0, "/suite bazaar tooltip - show or hide prices when hovering");
      reply(var0, "/suite bazaar budget 10m - only flips you can afford (0 = no limit)");
      reply(var0, "/suite bazaar tax 1.25 - your bazaar tax");
      reply(var0, "/suite bazaar margin 2 40 - lowest and highest profit percent");
      reply(var0, "/suite bazaar volume 10 - minimum trades per hour");
      reply(var0, "/suite bazaar rows 5 - how many to show on screen");
      return reply(var0, "/suite bazaar move 4 4 - move the on-screen list");
   }

   private static int budget(CommandContext<FabricClientCommandSource> var0) {
      double var1 = Coins.parse(StringArgumentType.getString(var0, "coins"));
      if (var1 < 0.0) {
         return badAmount(var0);
      }

      Config.get().budget = var1;
      return saved(var0, var1 == 0.0 ? "Budget limit removed" : "Budget set to " + Coins.compact(var1));
   }

   private static int badAmount(CommandContext<FabricClientCommandSource> var0) {
      ((FabricClientCommandSource)var0.getSource()).sendError(Component.literal("Type an amount like 500k, 10m or 1.5b"));
      return 0;
   }

   private static int saved(CommandContext<FabricClientCommandSource> var0, String var1) {
      Config.save();
      BazaarData.recalculateFlips();
      return reply(var0, var1);
   }

   private static int reply(Consumer<Component> var0, String var1) {
      var0.accept(Component.literal(var1).withStyle(ChatFormatting.GOLD));
      return 1;
   }

   private static int reply(CommandContext<FabricClientCommandSource> var0, String var1) {
      ((FabricClientCommandSource)var0.getSource()).sendFeedback(Component.literal(var1).withStyle(ChatFormatting.GOLD));
      return 1;
   }

   private static String onOff(boolean var0) {
      return var0 ? "on" : "off";
   }
}
