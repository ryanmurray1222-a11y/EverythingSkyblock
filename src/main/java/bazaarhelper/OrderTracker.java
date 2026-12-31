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
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;

public final class OrderTracker {
   private static final double HALF_STEP = 0.05;
   private static final Gson GSON = new Gson();
   private final Path file;
   private final UnaryOperator<String> idForName;
   private List<OrderTracker.Order> orders = new ArrayList();
   private double confirmPrice = -1.0;

   public OrderTracker(Path var1, UnaryOperator<String> var2) {
      this.file = var1;
      this.idForName = var2;
      this.load();
   }

   public List<OrderTracker.Order> orders() {
      return List.copyOf(this.orders);
   }

   public boolean hasOpenOrders() {
      return this.orders.stream().anyMatch(OrderTracker.Order::isOpen);
   }

   public void onConfirmScreen(double var1) {
      this.confirmPrice = var1;
   }

   public OrderTracker.Order onChat(String var1, double var2, long var4) {
      String var6 = BazaarChat.clean(var1);
      if (var6 == null) {
         return null;
      }

      OrderTracker.Order var7 = null;
      Matcher var8;
      if ((var8 = BazaarChat.BUY_ORDER.matcher(var6)).find()) {
         double var9 = BazaarChat.coins(var8, "coins") / BazaarChat.amount(var8);
         this.add(true, var8, var9, roundingError(var8), var4);
      } else if ((var8 = BazaarChat.SELL_OFFER.matcher(var6)).find()) {
         double var20 = BazaarChat.coins(var8, "coins") / BazaarChat.amount(var8) / (1.0 - var2 / 100.0);
         this.add(false, var8, var20, roundingError(var8) + var20 * 0.002, var4);
      } else if ((var8 = BazaarChat.ORDER_FLIPPED.matcher(var6)).find()) {
         OrderTracker.Order var21 = this.find(true, BazaarChat.item(var8), var0 -> true, BazaarChat.amount(var8));
         if (var21 != null) {
            this.orders.remove(var21);
            double var10 = var21.price + BazaarChat.coins(var8, "coins") / BazaarChat.amount(var8);
            this.add(false, var8, var10, var21.tolerance + roundingError(var8), var4);
         }
      } else if ((var8 = BazaarChat.BUY_FILLED.matcher(var6)).find()) {
         var7 = this.fill(true, var8);
      } else if ((var8 = BazaarChat.SELL_FILLED.matcher(var6)).find()) {
         var7 = this.fill(false, var8);
      } else if ((var8 = BazaarChat.BUY_CLAIMED.matcher(var6)).find()) {
         this.claim(true, var8);
      } else if ((var8 = BazaarChat.SELL_CLAIMED.matcher(var6)).find()) {
         this.claim(false, var8);
      } else if ((var8 = BazaarChat.SELL_CANCELLED.matcher(var6)).find()) {
         long var22 = BazaarChat.amount(var8);
         this.orders.remove(this.find(false, BazaarChat.item(var8), var2x -> var2x.isOpen() && var2x.amount >= var22, var22));
      } else {
         if (!(var8 = BazaarChat.BUY_CANCELLED.matcher(var6)).find()) {
            return null;
         }

         double var23 = BazaarChat.coins(var8, "coins");
         this.orders
            .stream()
            .filter(var2x -> var2x.buy && var2x.isOpen() && var2x.price * var2x.amount >= var23 * 0.99)
            .min(Comparator.comparingDouble(var2x -> var2x.price * var2x.amount - var23))
            .ifPresent(this.orders::remove);
      }

      this.save();
      return var7;
   }

   public boolean onOrdersMenu(List<OrderTracker.Order> var1) {
      List<OrderTracker.Order> var2 = new ArrayList<>(this.orders);
      boolean var3 = var1.size() != var2.size();

      for (OrderTracker.Order var5 : var1) {
         OrderTracker.Order var6 = (OrderTracker.Order)var2.stream()
            .filter(
               var1x -> var1x.buy == var5.buy
                  && var1x.id.equals(var5.id)
                  && var1x.amount == var5.amount
                  && Math.abs(var1x.price - var5.price) <= var1x.tolerance + 0.05
            )
            .min(Comparator.comparingDouble((OrderTracker.Order var1x) -> Math.abs(var1x.price - var5.price)))
            .orElse(null);
         if (var6 == null) {
            var3 = true;
         } else {
            var2.remove(var6);
            var3 |= var6.price != var5.price || var6.done != var5.done;
            var5.state = var6.state;
            var5.placedAt = var6.placedAt;
         }
      }

      if (!var3) {
         return false;
      }

      this.orders = new ArrayList(var1);
      this.save();
      return true;
   }

   public List<OrderTracker.Order> check(Function<String, BazaarProduct> var1, long var2) {
      ArrayList var4 = new ArrayList();
      boolean var5 = false;

      for (OrderTracker.Order var7 : this.orders) {
         if (var7.isOpen()) {
            BazaarProduct var8 = (BazaarProduct)var1.apply(var7.id);
            if (var8 != null) {
               OrderTracker.State var9 = stateOf(var7, var8, var2, this.orders);
               if (var9 != var7.state) {
                  if (var9.ordinal() > var7.state.ordinal()) {
                     var4.add(var7);
                  }

                  var7.state = var9;
                  var7.best = var7.buy ? var8.instantSell() : var8.instantBuy();
                  var5 = true;
               }
            }
         }
      }

      if (var5) {
         this.save();
      }

      return var4;
   }

   static OrderTracker.State stateOf(OrderTracker.Order var0, BazaarProduct var1, long var2, List<OrderTracker.Order> var4) {
      double var5 = var0.buy ? var1.instantSell() : var1.instantBuy();
      if (var5 <= 0.0) {
         return OrderTracker.State.BEST;
      } else {
         double var7 = var0.buy ? var5 - var0.price : var0.price - var5;
         if (var7 > var0.tolerance + 0.05) {
            return OrderTracker.State.OUTDATED;
         } else if (!(Math.abs(var7) > var0.tolerance + 0.05) && var2 > var0.placedAt) {
            long var9 = var4.stream()
               .filter(var1x -> var1x.isOpen() && var1x.buy == var0.buy && var1x.id.equals(var0.id) && Math.abs(var1x.price - var0.price) < 0.05)
               .count();
            int var11 = var0.buy ? var1.topBuyOrders() : var1.topSellOffers();
            return var11 > var9 ? OrderTracker.State.MATCHED : OrderTracker.State.BEST;
         } else {
            return OrderTracker.State.BEST;
         }
      }
   }

   private void add(boolean var1, Matcher var2, double var3, double var5, long var7) {
      String var9 = BazaarChat.item(var2);
      String var10 = (String)this.idForName.apply(var9);
      if (var10 != null && var3 > 0.0) {
         if (this.confirmPrice > 0.0 && Math.abs(this.confirmPrice - var3) <= var3 * 0.01) {
            var3 = this.confirmPrice;
            var5 = 0.0;
         } else if (var5 < 0.05) {
            var3 = Math.round(var3 * 10.0) / 10.0;
            var5 = 0.0;
         }

         this.orders.add(new OrderTracker.Order(var1, var9, var10, var3, var5, BazaarChat.amount(var2), false, var7));
      }

      this.confirmPrice = -1.0;
   }

   private OrderTracker.Order fill(boolean var1, Matcher var2) {
      OrderTracker.Order var3 = this.find(var1, BazaarChat.item(var2), OrderTracker.Order::isOpen, BazaarChat.amount(var2));
      if (var3 == null) {
         String var4 = BazaarChat.item(var2);
         return new OrderTracker.Order(var1, var4, (String)this.idForName.apply(var4), 0.0, 0.0, BazaarChat.amount(var2), true, 0L);
      } else {
         var3.done = true;
         return var3;
      }
   }

   private void claim(boolean var1, Matcher var2) {
      long var3 = BazaarChat.amount(var2);
      this.orders.remove(this.find(var1, BazaarChat.item(var2), var2x -> var2x.done || var2x.amount == var3, var3));
   }

   private OrderTracker.Order find(boolean var1, String var2, Predicate<OrderTracker.Order> var3, long var4) {
      return (OrderTracker.Order)this.orders
         .stream()
         .filter(var2x -> var2x.buy == var1 && var2x.item.equals(var2))
         .filter(var3)
         .min(Comparator.comparingLong(var2x -> Math.abs(var2x.amount - var4)))
         .orElse(null);
   }

   private static double roundingError(Matcher var0) {
      return 0.5 / BazaarChat.amount(var0);
   }

   private void load() {
      if (Files.exists(this.file, new LinkOption[0])) {
         try {
            OrderTracker.Order[] var1 = (OrderTracker.Order[])GSON.fromJson(Files.readString(this.file), OrderTracker.Order[].class);
            if (var1 == null) {
               return;
            }

            for (OrderTracker.Order var5 : var1) {
               if (var5 != null && var5.id != null && var5.item != null && var5.state != null) {
                  this.orders.add(var5);
               }
            }
         } catch (IOException | JsonParseException var6) {
            BazaarHelper.LOGGER.warn("Could not read saved orders", var6);
         }
      }
   }

   private void save() {
      try {
         Files.createDirectories(this.file.getParent(), new FileAttribute[0]);
         Files.writeString(this.file, GSON.toJson(this.orders), new OpenOption[0]);
      } catch (IOException var2) {
         BazaarHelper.LOGGER.warn("Could not save orders", var2);
      }
   }

   public static final class Order {
      final boolean buy;
      final String item;
      final String id;
      final double price;
      final double tolerance;
      final long amount;
      boolean done;
      OrderTracker.State state = OrderTracker.State.BEST;
      double best;
      long placedAt;

      Order(boolean var1, String var2, String var3, double var4, double var6, long var8, boolean var10, long var11) {
         this.buy = var1;
         this.item = var2;
         this.id = var3;
         this.price = var4;
         this.tolerance = var6;
         this.amount = var8;
         this.done = var10;
         this.placedAt = var11;
      }

      boolean isOpen() {
         return !this.done;
      }
   }

   public enum State {
      BEST,
      MATCHED,
      OUTDATED;
   }
}
