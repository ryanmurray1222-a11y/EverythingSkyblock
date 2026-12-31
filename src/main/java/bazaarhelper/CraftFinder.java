package bazaarhelper;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

public final class CraftFinder {
   private static final int KEEP = 50;

   private CraftFinder() {
   }

   public static List<CraftFlip> find(Map<String, BazaarProduct> var0, List<Recipe> var1, Config var2) {
      HashMap<String, CraftFlip> var3 = new HashMap<>();

      for (Recipe var5 : var1) {
         CraftFlip var6 = evaluate(var5, var0, var2);
         if (var6 != null) {
            var3.merge(var5.output(), var6, (var0x, var1x) -> var0x.flip().coinsPerHour() >= var1x.flip().coinsPerHour() ? var0x : var1x);
         }
      }

      return var3.values().stream().sorted(Comparator.comparingDouble((CraftFlip var0x) -> var0x.flip().coinsPerHour()).reversed()).limit(50L).toList();
   }

   private static CraftFlip evaluate(Recipe var0, Map<String, BazaarProduct> var1, Config var2) {
      BazaarProduct var3 = (BazaarProduct)var1.get(var0.output());
      if (var3 != null && !(var3.instantBuy() <= 0.0)) {
         double var4 = 0.0;
         double var6 = var3.weeklyBought() / 168.0;

         for (Entry var9 : var0.ingredients().entrySet()) {
            BazaarProduct var10 = (BazaarProduct)var1.get(var9.getKey());
            if (var10 == null) {
               return null;
            }

            double var11 = var2.craftInstantBuy ? var10.instantBuy() : var10.instantSell();
            if (var11 <= 0.0) {
               return null;
            }

            if (!var2.craftInstantBuy) {
               var11 += 0.1;
            }

            double var13 = (double)((Integer)var9.getValue()).intValue() / var0.count();
            var4 += var11 * var13;
            long var15 = var2.craftInstantBuy ? var10.weeklyBought() : var10.weeklySold();
            var6 = Math.min(var6, var15 / 168.0 / var13);
         }

         Flip var17 = FlipFinder.build(var0.output(), var4, var3.instantBuy() - 0.1, var6, var2.craftMaxMarginPercent, var2);
         return var17 == null ? null : new CraftFlip(var17, var0);
      } else {
         return null;
      }
   }
}
