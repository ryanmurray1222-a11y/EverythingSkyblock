package binscout.core;

import java.util.Map;

public record Bazaar(Map<String, Bazaar.Price> prices) {
   public static final Bazaar EMPTY = new Bazaar(Map.of());

   public Bazaar.Price get(String id) {
      return (Bazaar.Price)this.prices.get(id);
   }

   double cost(String id) {
      Bazaar.Price price = (Bazaar.Price)this.prices.get(id);
      if (price == null) {
         return 0.0;
      } else if (price.instantBuy() <= 0.0) {
         return price.instantSell();
      } else {
         return price.instantSell() > 0.0 ? Math.min(price.instantBuy(), price.instantSell() * 10.0) : price.instantBuy();
      }
   }

   public record Price(double instantBuy, double instantSell) {
   }
}
