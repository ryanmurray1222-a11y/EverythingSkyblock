package binscout.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;

public record PriceBook(Bazaar bazaar, Map<String, Double> market) {
   public static final PriceBook EMPTY = new PriceBook(Bazaar.EMPTY, Map.of());

   public static Map<String, Double> parseMarket(JsonObject response) {
      Map<String, Double> market = new HashMap();

      for (Entry<String, JsonElement> entry : response.entrySet()) {
         market.put((String)entry.getKey(), SkyItem.number(response, (String)entry.getKey()));
      }

      return market;
   }

   public double price(String id) {
      if (id.equals("SKYBLOCK_COIN")) {
         return 1.0;
      }

      double cost = this.bazaar.cost(id);
      return cost > 0.0 ? cost : (Double)this.market.getOrDefault(id, 0.0);
   }

   double enchant(String name, int level) {
      double price = this.price(SkyItem.enchantId(name, level));
      return price > 0.0 ? price : (Double)this.market.getOrDefault(name.toUpperCase(Locale.ROOT) + ";" + level, 0.0);
   }
}
