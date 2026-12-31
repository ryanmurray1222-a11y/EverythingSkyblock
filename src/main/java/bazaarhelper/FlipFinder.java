package bazaarhelper;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

public final class FlipFinder {
   static final double HOURS_PER_WEEK = 168.0;
   static final double PRICE_STEP = 0.1;
   private static final int KEEP = 50;

   private FlipFinder() {
   }

   public static List<Flip> find(Collection<BazaarProduct> var0, Config var1) {
      ArrayList var2 = new ArrayList();

      for (BazaarProduct var4 : var0) {
         if (!(var4.instantBuy() <= 0.0) && !(var4.instantSell() <= 0.0)) {
            double var5 = Math.min(var4.weeklyBought(), var4.weeklySold()) / 168.0;
            Flip var7 = build(var4.id(), var4.instantSell() + 0.1, var4.instantBuy() - 0.1, var5, var1.maxMarginPercent, var1);
            if (var7 != null) {
               var2.add(var7);
            }
         }
      }

      var2.sort(Comparator.comparingDouble(Flip::coinsPerHour).reversed());
      return List.copyOf(var2.subList(0, Math.min(50, var2.size())));
   }

   static Flip build(String var0, double var1, double var3, double var5, double var7, Config var9) {
      double var10 = var3 * (1.0 - var9.taxPercent / 100.0) - var1;
      double var12 = var10 / var1 * 100.0;
      if (var10 <= 0.0 || var12 < var9.minMarginPercent) {
         return null;
      }

      if (var12 > var7) {
         return null;
      }

      if (var5 < var9.minUnitsPerHour) {
         return null;
      }

      if (var9.budget > 0.0) {
         double var14 = Math.floor(var9.budget / var1);
         if (var14 < 1.0) {
            return null;
         }

         var5 = Math.min(var5, var14);
      }

      return new Flip(var0, var1, var3, var10, var12, var5, var10 * var5);
   }
}
