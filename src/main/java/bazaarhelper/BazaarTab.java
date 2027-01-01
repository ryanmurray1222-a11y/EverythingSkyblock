package bazaarhelper;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import skysuite.Numbers;
import skysuite.Page;
import skysuite.Tab;

public final class BazaarTab implements Tab {
   private static final double ANY = 1.0E15;

   @Override
   public String name() {
      return "Bazaar Helper";
   }

   @Override
   public void build(Page page) {
      Config c = Config.get();
      page.heading("Look up (answers in chat)");
      page.chatButton("Top flips", "Same as /suite bazaar list.", () -> FlipCommand.list(chat()));
      page.chatButton("Top craft flips", "Same as /suite bazaar crafts.", () -> FlipCommand.crafts(chat()));
      page.chatButton("Top NPC flips", "Buy on the bazaar, sell to an NPC. Same as /suite bazaar npc.", () -> FlipCommand.npc(chat()));
      page.chatButton("My orders", "Your orders and whether they're still the best price.", () -> FlipCommand.orders(chat()));
      page.chatButton("Daily limit", "How much of the daily bazaar limit you've used.", () -> FlipCommand.limit(chat()));
      page.chatButton("Session profit", "What you made this session.", () -> FlipCommand.profit(chat()));
      page.chatButton("Reset session profit", "Clear the session profit.", () -> {
         BazaarHelper.profits().resetSession();
         chat().accept(Component.literal("Session profit reset"));
      });

      page.heading("Prices and orders");
      page.toggle("Tooltip prices", "Show bazaar prices when you hover over an item.", () -> c.showTooltips, () -> c.showTooltips = !c.showTooltips);
      page.toggle("Order colors", "Color your orders in the Manage Orders menu.", () -> c.showOrderOverlay, () -> c.showOrderOverlay = !c.showOrderOverlay);
      page.toggle("Order alerts", "Say when an order is matched, outdated or filled.", () -> c.orderAlerts, () -> c.orderAlerts = !c.orderAlerts);
      page.toggle("MAX button", "Show the MAX button in the buy order menu.", () -> c.showMaxBuy, () -> c.showMaxBuy = !c.showMaxBuy);

      page.heading("Flip list on screen");
      page.toggle("Flip list", "Show the list of flips on screen.", () -> c.showFlips, () -> c.showFlips = !c.showFlips);
      page.toggle("Craft flip table", "Show craft flips below the bazaar flips.", () -> c.showCrafts, () -> c.showCrafts = !c.showCrafts);
      page.toggle("NPC flip table", "Show what you can buy on the bazaar and sell to an NPC for more.", () -> c.showNpc, () -> c.showNpc = !c.showNpc);
      page.choice(
         () -> "Show: " + (c.showFlipsEverywhere ? "§eeverywhere" : "§eat the bazaar"),
         "Show the list everywhere, or only at the bazaar.",
         () -> c.showFlipsEverywhere = !c.showFlipsEverywhere
      );
      page.number("NPC distance", "How close to a Bazaar NPC to show the list, 1 to 50 blocks.", Numbers.write(c.npcRadius), 1.0, 50.0, v -> c.npcRadius = v);
      page.number("Flips to show", "From 1 to 20.", Numbers.write(c.flipRows), 1.0, 20.0, v -> c.flipRows = (int)v);
      page.number("Position X", "Distance from the left of the screen.", Numbers.write(c.hudX), 0.0, 10000.0, v -> c.hudX = (int)v);
      page.number("Position Y", "Distance from the top of the screen.", Numbers.write(c.hudY), 0.0, 10000.0, v -> c.hudY = (int)v);

      page.heading("Which flips to show");
      page.number("Budget", "Only flips you can afford. 0 means no limit.", Numbers.write(c.budget), 0.0, ANY, v -> c.budget = v);
      page.number("Bazaar tax %", "Your bazaar tax, 0 to 10.", Numbers.write(c.taxPercent), 0.0, 10.0, v -> c.taxPercent = v);
      page.number("Min margin %", "Lowest profit percent.", Numbers.write(c.minMarginPercent), 0.0, ANY, v -> c.minMarginPercent = v);
      page.number("Max margin %", "Highest profit percent for bazaar flips.", Numbers.write(c.maxMarginPercent), 0.0, ANY, v -> c.maxMarginPercent = v);
      page.number("Max craft margin", "Highest profit percent for craft flips.", Numbers.write(c.craftMaxMarginPercent), 0.0, ANY, v -> c.craftMaxMarginPercent = v);
      page.number("Min trades/hour", "Hide items that trade less often than this.", Numbers.write(c.minUnitsPerHour), 0.0, ANY, v -> c.minUnitsPerHour = v);
      page.choice(
         () -> "Craft cost: " + (c.craftInstantBuy ? "§einstant buy" : "§ebuy order"),
         "How to price craft materials.",
         () -> c.craftInstantBuy = !c.craftInstantBuy
      );

      page.heading("Good flip alerts");
      page.toggle("Flip alerts", "Say when a good flip appears.", () -> c.alerts, () -> c.alerts = !c.alerts);
      page.number("Alert at max/hour", "Alert when a flip's max/hour reaches this.", Numbers.write(c.alertCoinsPerHour), 0.0, ANY, v -> c.alertCoinsPerHour = v);

      page.heading("Daily limit");
      page.toggle("Limit tracker", "Show the daily limit above the bazaar menu.", () -> c.showLimit, () -> c.showLimit = !c.showLimit);
      page.number("Text height", "How far above the menu the limit text sits, 0 to 200.", Numbers.write(c.limitGap), 0.0, 200.0, v -> c.limitGap = (int)v);
      page.number(
         "Used today",
         "Correct the amount of the limit you've used today, like 2b.",
         Coins.compact(BazaarHelper.limit().used(System.currentTimeMillis())).toLowerCase(java.util.Locale.ROOT),
         0.0,
         ANY,
         v -> BazaarHelper.limit().set(v, System.currentTimeMillis())
      );
   }

   @Override
   public void save() {
      Config.save();
      BazaarData.recalculateFlips();
   }

   private static Consumer<Component> chat() {
      return message -> {
         Minecraft client = Minecraft.getInstance();
         if (client.player != null) {
            client.player.sendSystemMessage(message);
         }
      };
   }
}
