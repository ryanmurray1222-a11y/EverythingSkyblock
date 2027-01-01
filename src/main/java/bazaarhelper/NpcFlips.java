package bazaarhelper;

import dev.everythingsb.util.Market;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Things an NPC pays more for than a buy order on the bazaar costs. NPC prices come from Hypixel's public item list. */
public final class NpcFlips {
   private static List<Flip> found = List.of();
   private static long foundAt;

   private NpcFlips() {
   }

   public static List<Flip> find(Config config) {
      // drawn every frame, so only worked out once a second
      if (System.currentTimeMillis() - foundAt < 1000L) {
         return found;
      }

      List<Flip> flips = new ArrayList<>();
      for (BazaarProduct product : BazaarData.latest().values()) {
         double npc = Market.npcPrice(product.id());
         double buy = product.instantSell() + FlipFinder.PRICE_STEP;
         double profit = npc - buy;
         // how many people instantly sell, because those fill your order
         double perHour = product.weeklySold() / FlipFinder.HOURS_PER_WEEK;
         if (npc <= 0.0 || product.instantSell() <= 0.0 || profit <= 0.0 || perHour < config.minUnitsPerHour) {
            continue;
         }

         if (config.budget > 0.0) {
            perHour = Math.min(perHour, Math.floor(config.budget / buy));
         }

         if (perHour >= 1.0) {
            flips.add(new Flip(product.id(), buy, npc, profit, profit / buy * 100.0, perHour, profit * perHour));
         }
      }

      flips.sort(Comparator.comparingDouble(Flip::coinsPerHour).reversed());
      found = List.copyOf(flips.subList(0, Math.min(50, flips.size())));
      foundAt = System.currentTimeMillis();
      return found;
   }
}
