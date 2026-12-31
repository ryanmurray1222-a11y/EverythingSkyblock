package bazaarhelper;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class FlipAlerts {
   private static final long REPEAT_MILLIS = 1800000L;
   private final Map<String, Long> lastAlert = new HashMap();
   private Set<String> goodLastTime;

   public synchronized FlipAlerts.Alert check(List<Flip> var1, List<CraftFlip> var2, PriceTrends var3, Config var4, long var5) {
      HashSet var7 = new HashSet();
      FlipAlerts.Alert var8 = null;

      for (Flip var10 : var1) {
         var8 = this.consider(new FlipAlerts.Alert(var10, false), var7, var8, var3, var4, var5);
      }

      for (CraftFlip var13 : var2) {
         var8 = this.consider(new FlipAlerts.Alert(var13.flip(), true), var7, var8, var3, var4, var5);
      }

      boolean var12 = this.goodLastTime == null;
      this.goodLastTime = var7;
      if (!var12 && var8 != null && var4.alerts) {
         this.lastAlert.put(var8.key(), var5);
         return var8;
      } else {
         return null;
      }
   }

   private FlipAlerts.Alert consider(FlipAlerts.Alert var1, Set<String> var2, FlipAlerts.Alert var3, PriceTrends var4, Config var5, long var6) {
      Flip var8 = var1.flip();
      if (!(var8.coinsPerHour() < var5.alertCoinsPerHour) && !var4.isFalling(var8.id())) {
         var2.add(var1.key());
         if (this.goodLastTime != null && !this.goodLastTime.contains(var1.key())) {
            Long var9 = (Long)this.lastAlert.get(var1.key());
            if (var9 != null && var6 - var9 < 1800000L) {
               return var3;
            } else {
               return var3 != null && !(var8.coinsPerHour() > var3.flip().coinsPerHour()) ? var3 : var1;
            }
         } else {
            return var3;
         }
      } else {
         return var3;
      }
   }

   public record Alert(Flip flip, boolean craft) {
      String key() {
         return (this.craft ? "craft:" : "flip:") + this.flip.id();
      }
   }
}
