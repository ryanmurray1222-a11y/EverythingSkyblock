package binscout;

import binscout.core.Config;
import java.util.LinkedHashMap;
import skysuite.Numbers;
import skysuite.Page;
import skysuite.Tab;

public final class BinScoutTab implements Tab {
   private static final double ANY = 1.0E15;

   @Override
   public String name() {
      return "BinScout";
   }

   @Override
   public void build(Page page) {
      Config c = BinScoutClient.config();
      page.heading("Search (answers in chat)");
      page.chatButton("Find BIN flips", "Same as /suite binscout flips.", BinScoutClient::findFlips);
      page.chatButton("Find craft flips", "Same as /suite binscout crafts.", BinScoutClient::findCrafts);

      page.heading("Item prices");
      page.toggle("Item prices", "Show prices when you hover over an item.", () -> c.tooltips, () -> c.tooltips = !c.tooltips);
      page.toggle(
         "Bazaar item prices",
         "Also show buy and sell prices on Bazaar items. Off by default, because Bazaar Helper already shows them.",
         () -> c.bazaarPrices,
         () -> c.bazaarPrices = !c.bazaarPrices
      );
      page.toggle(
         "Always show breakdown", "Show what each upgrade adds without holding Shift.", () -> c.alwaysBreakdown, () -> c.alwaysBreakdown = !c.alwaysBreakdown
      );
      page.toggle(
         "Upgrades at full price",
         "On counts upgrades at their full price. Off uses the upgrade percentages.",
         () -> c.countUpgradesInFull,
         () -> c.countUpgradesInFull = !c.countUpgradesInFull
      );

      page.heading("Auction flips");
      page.toggle("Auction House table", "Show the flip table beside the Auction House menu.", () -> c.panel, () -> c.panel = !c.panel);
      page.toggle(
         "Estimate missing averages",
         "Works them out from everything for sale, only for items this mod hasn't seen enough sales of yet.",
         () -> c.estimateFromListings,
         () -> c.estimateFromListings = !c.estimateFromListings
      );
      page.toggle("Chat alerts", "Send a chat message when a good flip appears.", () -> c.alerts, () -> c.alerts = !c.alerts);
      page.number("Min profit", "Hide flips that make less than this.", Numbers.write(c.minProfit), 0.0, ANY, v -> c.minProfit = v);
      page.number("Alert profit", "The smallest profit worth a chat message.", Numbers.write(c.alertProfit), 0.0, ANY, v -> c.alertProfit = v);
      page.number("Budget", "The most to spend on one flip. 0 means no limit.", Numbers.write(c.budget), 0.0, ANY, v -> c.budget = v);
      page.number(
         "Min margin %", "Hide flips with a lower profit than this percentage of the cost.", Numbers.write(c.minMargin), 0.0, ANY, v -> c.minMargin = v
      );
      page.number("Min sales a day", "Hide items that sell less often than this.", Numbers.write(c.minSalesPerDay), 0.0, ANY, v -> c.minSalesPerDay = v);
      page.number("Flips to show", "From 1 to 10.", Numbers.write(c.maxResults), 1.0, 10.0, v -> c.maxResults = (int)v);

      page.heading("Upgrade percentages (how much of its price counts)");

      for (String group : Config.defaultShares().keySet()) {
         String percent = Numbers.write(Math.round(c.savedShare(group) * 1000.0) / 10.0);
         page.number(group, "The percentage of its price that counts.", percent, 0.0, ANY, v -> {
            if (c.upgradeShares == null) {
               c.upgradeShares = new LinkedHashMap<>();
            }

            c.upgradeShares.put(group, v / 100.0);
         });
      }

      page.button("Reset percentages", "Put every percentage back.", () -> {
         c.upgradeShares = Config.defaultShares();
         page.reload();
      });
   }

   @Override
   public void save() {
      BinScoutClient.saveConfig();
   }
}
