package bazaarhelper;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

public final class PriceTrends {
   public static final int WINDOW_MINUTES = 30;
   public static final double STEADY_PERCENT = 0.5;
   private static final long WINDOW_MILLIS = 1800000L;
   private static final long MINIMUM_MILLIS = 300000L;
   private static final long SPACING_MILLIS = 50000L;
   private final Deque<PriceTrends.Snapshot> history = new ArrayDeque();
   private volatile Map<String, Double> changes = Map.of();

   public synchronized void record(Collection<BazaarProduct> var1, long var2) {
      while (!this.history.isEmpty() && var2 - ((PriceTrends.Snapshot)this.history.peekFirst()).time > 1800000L) {
         this.history.removeFirst();
      }

      Map<String, Double> var4 = new HashMap<>();

      for (BazaarProduct var6 : var1) {
         if (var6.instantBuy() > 0.0 && var6.instantSell() > 0.0) {
            var4.put(var6.id().intern(), (var6.instantBuy() + var6.instantSell()) / 2.0);
         }
      }

      if (this.history.isEmpty() || var2 - ((PriceTrends.Snapshot)this.history.peekLast()).time >= 50000L) {
         this.history.addLast(new PriceTrends.Snapshot(var2, var4));
      }

      PriceTrends.Snapshot var7 = (PriceTrends.Snapshot)this.history.peekFirst();
      if (var2 - var7.time < 300000L) {
         this.changes = Map.of();
      } else {
         Map<String, Double> var8 = new HashMap<>();
         var4.forEach((var2x, var3) -> {
            Double var4x = (Double)var7.prices.get(var2x);
            if (var4x != null) {
               var8.put(var2x, (var3 - var4x) / var4x * 100.0);
            }
         });
         this.changes = var8;
      }
   }

   public Double change(String var1) {
      return (Double)this.changes.get(var1);
   }

   public boolean isFalling(String var1) {
      Double var2 = this.change(var1);
      return var2 != null && var2 < -0.5;
   }

   private record Snapshot(long time, Map<String, Double> prices) {
   }
}
