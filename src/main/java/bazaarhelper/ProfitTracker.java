package bazaarhelper;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileAttribute;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.function.ToDoubleFunction;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;

public final class ProfitTracker {
   private static final double SAME_PRICE = 0.02;
   private static final int MOST_STEPS = 3;
   private static final double MINOR_SHARE = 0.1;
   private static final int ORDERS_REMEMBERED = 10;
   private static final Gson GSON = new Gson();
   private final Path file;
   private final List<Recipe> recipes;
   private final UnaryOperator<String> displayName;
   private final ToDoubleFunction<String> marketPrice;
   private final Map<String, Double> profitByItem = new HashMap();
   private ProfitTracker.Saved saved = new ProfitTracker.Saved();
   private double profit;
   private int sales;
   private long startedAt;

   public ProfitTracker(Path var1, List<Recipe> var2, UnaryOperator<String> var3, ToDoubleFunction<String> var4) {
      this.file = var1;
      this.recipes = var2;
      this.displayName = var3;
      this.marketPrice = var4;
      this.load();
   }

   public double profit() {
      return this.profit;
   }

   /** Longer without a trade than this and you were doing something else. */
   private static final long IDLE = 900000L;
   /** Never works with less than this, or one good first flip would promise billions. */
   private static final long SHORTEST = 600000L;
   private long tradingMs;
   private long lastTrade;
   /** Bought this session and not sold yet, by item name. */
   private final Map<String, Long> bought = new HashMap<>();

   /**
    * What an hour of trading like this should make: profit so far, plus what the stock bought this session should still
    * bring in, over the time spent trading. 0 before the first trade.
    */
   public double perHour() {
      if (this.startedAt == 0L) {
         return 0.0;
      }

      long time = this.tradingMs + Math.min(IDLE, System.currentTimeMillis() - this.lastTrade);
      return (this.profit + this.expected()) / (Math.max(SHORTEST, time) / 3600000.0);
   }

   /** What selling the rest would add at today's sell offer price after tax. Things bought for crafting count as 0. */
   private double expected() {
      double total = 0.0;

      for (Entry<String, Long> each : this.bought.entrySet()) {
         ProfitTracker.Stock stock = this.saved.stock.get(each.getKey());
         String id = BazaarData.idForName(each.getKey());
         if (stock != null && stock.amount > 0L && id != null) {
            double sells = this.marketPrice.applyAsDouble(id) * (1.0 - Config.get().taxPercent / 100.0);
            total += Math.max(0.0, sells - stock.cost / stock.amount) * Math.min(each.getValue(), stock.amount);
         }
      }

      return total;
   }

   private void traded() {
      long now = System.currentTimeMillis();
      if (this.startedAt == 0L) {
         this.startedAt = now;
      } else {
         this.tradingMs += Math.min(IDLE, now - this.lastTrade);
      }

      this.lastTrade = now;
   }

   public int sales() {
      return this.sales;
   }

   public Map<String, Double> profitByItem() {
      return this.profitByItem;
   }

   public void resetSession() {
      this.profit = 0.0;
      this.sales = 0;
      this.startedAt = 0L;
      this.tradingMs = 0L;
      this.bought.clear();
      this.profitByItem.clear();
   }

   public void onChat(String var1) {
      String var2 = BazaarChat.clean(var1);
      if (var2 != null) {
         Matcher var3;
         if ((var3 = BazaarChat.BOUGHT.matcher(var2)).find()) {
            this.addStock(BazaarChat.item(var3), BazaarChat.amount(var3), BazaarChat.coins(var3, "coins"));
         } else if ((var3 = BazaarChat.BUY_ORDER.matcher(var2)).find()) {
            this.rememberOrder(BazaarChat.item(var3), BazaarChat.coins(var3, "coins") / BazaarChat.amount(var3));
         } else if ((var3 = BazaarChat.BUY_CLAIMED.matcher(var2)).find()) {
            double var4 = this.orderPrice(BazaarChat.item(var3), BazaarChat.coins(var3, "each"));
            this.addStock(BazaarChat.item(var3), BazaarChat.amount(var3), var4 > 0.0 ? var4 * BazaarChat.amount(var3) : BazaarChat.coins(var3, "coins"));
         } else if ((var3 = BazaarChat.ORDER_FLIPPED.matcher(var2)).find()) {
            double var10 = this.lastOrderPrice(BazaarChat.item(var3));
            if (var10 > 0.0) {
               this.addStock(BazaarChat.item(var3), BazaarChat.amount(var3), var10 * BazaarChat.amount(var3));
            }
         } else {
            if (!(var3 = BazaarChat.SOLD.matcher(var2)).find() && !(var3 = BazaarChat.SELL_CLAIMED.matcher(var2)).find()) {
               return;
            }

            this.sell(BazaarChat.item(var3), BazaarChat.amount(var3), BazaarChat.coins(var3, "coins"));
         }

         this.traded();

         this.save();
      }
   }

   private void sell(String var1, long var2, double var4) {
      if (var2 > 0L && !(var4 < 0.0)) {
         Map<String, List<Recipe>> var6 = new HashMap<>();

         for (Recipe var8 : this.recipes) {
            var6.computeIfAbsent(this.displayName.apply(var8.output()), var0 -> new ArrayList<>()).add(var8);
         }

         long var21 = 0L;
         double var9 = 0.0;
         Map<String, ProfitTracker.Stock> var11 = this.saved.stock;
         long var12 = 1L;
         long var14 = var2;

         for (long var16 = var2; var12 <= var14; var16 = var12 + (var14 - var12) / 2L) {
            Map<String, ProfitTracker.Stock> var18 = copy(this.saved.stock);
            double var19 = this.obtain(var1, var16, 3, var18, var6);
            if (var19 >= 0.0) {
               var21 = var16;
               var9 = var19;
               var11 = var18;
               var12 = var16 + 1L;
            } else {
               var14 = var16 - 1L;
            }
         }

         if (var21 != 0L) {
            this.saved.stock = var11;
            double var22 = var4 / var2 * var21 - var9;
            this.profit += var22;
            this.sales++;
            this.profitByItem.merge(var1, var22, Double::sum);
         }
      }
   }

   private double obtain(String var1, long var2, int var4, Map<String, ProfitTracker.Stock> var5, Map<String, List<Recipe>> var6) {
      ProfitTracker.Stock var7 = (ProfitTracker.Stock)var5.get(var1);
      long var8 = var7 == null ? 0L : Math.min(var2, var7.amount);
      double var10 = var8 == 0L ? 0.0 : take(var5, var1, var8);
      long var12 = var2 - var8;
      if (var12 == 0L) {
         return var10;
      }

      if (var4 == 0) {
         return -1.0;
      }

      for (Recipe var15 : var6.getOrDefault(var1, List.of())) {
         Map<String, ProfitTracker.Stock> var16 = copy(var5);
         long var17 = Math.ceilDiv(var12, var15.count());
         double var19 = this.craft(var15, var17, var4 - 1, var16, var6);
         if (!(var19 < 0.0)) {
            long var21 = var17 * var15.count();
            add(var16, var1, var21 - var12, var19 * (var21 - var12) / var21);
            var5.clear();
            var5.putAll(var16);
            return var10 + var19 * var12 / var21;
         }
      }

      return -1.0;
   }

   private double craft(Recipe var1, long var2, int var4, Map<String, ProfitTracker.Stock> var5, Map<String, List<Recipe>> var6) {
      double var7 = 0.0;

      for (Entry var10 : var1.ingredients().entrySet()) {
         long var11 = var2 * ((Integer)var10.getValue()).intValue();
         Map<String, ProfitTracker.Stock> var13 = copy(var5);
         double var14 = this.obtain((String)this.displayName.apply((String)var10.getKey()), var11, var4, var13, var6);
         if (var14 >= 0.0) {
            var5.clear();
            var5.putAll(var13);
         } else {
            if (!this.isMinor(var1, (String)var10.getKey())) {
               return -1.0;
            }

            var14 = this.marketPrice.applyAsDouble((String)var10.getKey()) * var11;
         }

         var7 += var14;
      }

      return var7;
   }

   private boolean isMinor(Recipe var1, String var2) {
      double var3 = 0.0;

      for (Entry var6 : var1.ingredients().entrySet()) {
         double var7 = this.marketPrice.applyAsDouble((String)var6.getKey());
         if (var7 <= 0.0) {
            return false;
         }

         var3 += var7 * ((Integer)var6.getValue()).intValue();
      }

      return this.marketPrice.applyAsDouble(var2) * ((Integer)var1.ingredients().get(var2)).intValue() <= var3 * 0.1;
   }

   private void addStock(String var1, long var2, double var4) {
      add(this.saved.stock, var1, var2, var4);
      if (var2 > 0L) {
         this.bought.merge(var1, var2, Long::sum);
      }
   }

   private static void add(Map<String, ProfitTracker.Stock> var0, String var1, long var2, double var4) {
      if (var2 > 0L && !(var4 < 0.0)) {
         ProfitTracker.Stock var6 = (ProfitTracker.Stock)var0.computeIfAbsent(var1, var0x -> new ProfitTracker.Stock());
         var6.amount += var2;
         var6.cost += var4;
      }
   }

   private static double take(Map<String, ProfitTracker.Stock> var0, String var1, long var2) {
      ProfitTracker.Stock var4 = (ProfitTracker.Stock)var0.get(var1);
      double var5 = var4.cost * var2 / var4.amount;
      var4.amount -= var2;
      var4.cost -= var5;
      if (var4.amount == 0L) {
         var0.remove(var1);
      }

      return var5;
   }

   private static Map<String, ProfitTracker.Stock> copy(Map<String, ProfitTracker.Stock> var0) {
      Map<String, ProfitTracker.Stock> var1 = new HashMap<>();
      var0.forEach((var1x, var2) -> add(var1, var1x, var2.amount, var2.cost));
      return var1;
   }

   private void rememberOrder(String var1, double var2) {
      List var4 = (List)this.saved.orders.computeIfAbsent(var1, var0 -> new ArrayList());
      var4.add(var2);
      if (var4.size() > 10) {
         var4.removeFirst();
      }
   }

   private double orderPrice(String var1, double var2) {
      double var4 = -1.0;

      for (double var7 : this.saved.orders.getOrDefault(var1, List.of())) {
         boolean var9 = var4 < 0.0 || Math.abs(var7 - var2) <= Math.abs(var4 - var2);
         if (Math.abs(var7 - var2) <= var2 * 0.02 && var9) {
            var4 = var7;
         }
      }

      return var4;
   }

   private double lastOrderPrice(String var1) {
      List<Double> var2 = this.saved.orders.getOrDefault(var1, List.of());
      return var2.isEmpty() ? -1.0 : (Double)var2.getLast();
   }

   private void load() {
      if (Files.exists(this.file, new LinkOption[0])) {
         try {
            ProfitTracker.Saved var1 = (ProfitTracker.Saved)GSON.fromJson(Files.readString(this.file), ProfitTracker.Saved.class);
            if (var1 != null && var1.stock != null && var1.orders != null) {
               this.saved = var1;
            }
         } catch (IOException | JsonParseException var2) {
            BazaarHelper.LOGGER.warn("Could not read saved purchases", var2);
         }
      }
   }

   private void save() {
      try {
         Files.createDirectories(this.file.getParent(), new FileAttribute[0]);
         Files.writeString(this.file, GSON.toJson(this.saved), new OpenOption[0]);
      } catch (IOException var2) {
         BazaarHelper.LOGGER.warn("Could not save purchases", var2);
      }
   }

   private static class Saved {
      Map<String, ProfitTracker.Stock> stock = new HashMap();
      Map<String, List<Double>> orders = new HashMap();
   }

   private static class Stock {
      long amount;
      double cost;
   }
}
