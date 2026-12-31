package bazaarhelper;

import com.google.gson.Gson;
import java.io.Reader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class BazaarParser {
   private static final Gson GSON = new Gson();

   private BazaarParser() {
   }

   public static BazaarParser.Prices parseBazaar(Reader var0) {
      BazaarParser.BazaarResponse var1 = (BazaarParser.BazaarResponse)GSON.fromJson(var0, BazaarParser.BazaarResponse.class);
      if (var1 != null && var1.success && var1.products != null) {
         HashMap var2 = new HashMap();
         var1.products
            .forEach(
               (var1x, var2x) -> {
                  if (var2x != null) {
                     BazaarParser.QuickStatus var3 = var2x.quick_status != null ? var2x.quick_status : new BazaarParser.QuickStatus();
                     var2.put(
                        var1x,
                        new BazaarProduct(
                           var1x,
                           bestPrice(var2x.buy_summary),
                           bestPrice(var2x.sell_summary),
                           var3.buyMovingWeek,
                           var3.sellMovingWeek,
                           ordersAtBest(var2x.buy_summary),
                           ordersAtBest(var2x.sell_summary)
                        )
                     );
                  }
               }
            );
         return new BazaarParser.Prices(Map.copyOf(var2), var1.lastUpdated);
      } else {
         throw new IllegalStateException("Hypixel sent an unsuccessful bazaar response");
      }
   }

   public static Map<String, String> parseItemNames(Reader var0) {
      BazaarParser.ItemsResponse var1 = (BazaarParser.ItemsResponse)GSON.fromJson(var0, BazaarParser.ItemsResponse.class);
      if (var1 != null && var1.success && var1.items != null) {
         HashMap var2 = new HashMap();

         for (BazaarParser.Item var4 : var1.items) {
            if (var4 != null && var4.id != null && var4.name != null) {
               var2.put(var4.id, var4.name.replaceAll("§.|%%[a-z_]+%%", "").trim());
            }
         }

         return Map.copyOf(var2);
      } else {
         throw new IllegalStateException("Hypixel sent an unsuccessful items response");
      }
   }

   private static double bestPrice(List<BazaarParser.Order> var0) {
      return var0 != null && !var0.isEmpty() ? ((BazaarParser.Order)var0.getFirst()).pricePerUnit : 0.0;
   }

   private static int ordersAtBest(List<BazaarParser.Order> var0) {
      return var0 != null && !var0.isEmpty() ? ((BazaarParser.Order)var0.getFirst()).orders : 0;
   }

   private static class BazaarResponse {
      boolean success;
      long lastUpdated;
      Map<String, BazaarParser.Product> products;
   }

   private static class Item {
      String id;
      String name;
   }

   private static class ItemsResponse {
      boolean success;
      List<BazaarParser.Item> items;
   }

   private static class Order {
      double pricePerUnit;
      int orders;
   }

   public record Prices(Map<String, BazaarProduct> products, long time) {
   }

   private static class Product {
      List<BazaarParser.Order> buy_summary;
      List<BazaarParser.Order> sell_summary;
      BazaarParser.QuickStatus quick_status;
   }

   private static class QuickStatus {
      long buyMovingWeek;
      long sellMovingWeek;
   }
}
