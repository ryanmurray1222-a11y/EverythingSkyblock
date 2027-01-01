package binscout.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class Flips {
   private static final int MIN_LISTINGS = 4;

   private Flips() {
   }

   public static Double basePrice(Flips.Asking asking, Double average) {
      if (average == null) {
         return asking == null ? null : asking.lowest();
      } else {
         return asking == null ? average : Math.min(average, asking.ceiling());
      }
   }

   public static List<Flips.Listing> parsePage(JsonObject page, long now) {
      List<Flips.Listing> listings = new ArrayList();

      for (JsonElement element : page.getAsJsonArray("auctions")) {
         JsonObject auction = element.getAsJsonObject();
         if (SkyItem.number(auction, "bin") != 0.0
            && SkyItem.number(auction, "claimed") == 0.0
            && !(SkyItem.number(auction, "highest_bid_amount") > 0.0)
            && !(SkyItem.number(auction, "end") <= now)) {
            try {
               JsonObject stack = stack(auction);
               SkyItem item = item(stack);
               double price = SkyItem.number(auction, "starting_bid");
               if (item != null && !(price <= 0.0)) {
                  listings.add(
                     new Flips.Listing(
                        SkyItem.string(auction, "uuid"),
                        SkyItem.string(auction, "item_name"),
                        item.light(),
                        price,
                        Math.max(1, SkyItem.integer(stack, "Count")),
                        (long)SkyItem.number(auction, "end"),
                        item.kind(),
                        item.hasAuctionPrice()
                     )
                  );
               }
            } catch (Exception var13) {
            }
         }
      }

      return listings;
   }

   private static JsonObject stack(JsonObject auction) throws Exception {
      JsonElement bytes = auction.get("item_bytes");
      String encoded = bytes.isJsonObject() ? SkyItem.string(bytes.getAsJsonObject(), "data") : bytes.getAsString();
      return NbtJson.decode(encoded).getAsJsonArray("i").get(0).getAsJsonObject();
   }

   private static SkyItem item(JsonObject stack) {
      return SkyItem.of(SkyItem.object(SkyItem.object(stack, "tag"), "ExtraAttributes"));
   }

   /** Adds BIN sales from Hypixel's recently ended auctions. Bids aren't counted, because they often end far off the usual price. */
   public static void record(JsonObject ended, java.util.Set<String> seen, SaleLog log, long now) {
      for (JsonElement element : ended.getAsJsonArray("auctions")) {
         JsonObject auction = element.getAsJsonObject();
         double price = SkyItem.number(auction, "price");
         if (!seen.add(SkyItem.string(auction, "auction_id")) || SkyItem.number(auction, "bin") == 0.0 || price <= 0.0) {
            continue;
         }

         try {
            JsonObject stack = stack(auction);
            SkyItem item = item(stack);
            if (item == null || !item.hasAuctionPrice()) {
               continue;
            }

            double each = price / Math.max(1, SkyItem.integer(stack, "Count"));
            log.sold(item.key(), each, now);
            if (!item.kind().isEmpty()) {
               log.sold(item.key() + "@" + item.kind(), each, now);
            }
         } catch (Exception ignored) {
         }
      }
   }

   public static Map<String, Flips.Asking> askingPrices(Collection<Flips.Listing> listings) {
      Map<String, List<Double>> byItem = new HashMap();

      for (Flips.Listing listing : listings) {
         if (!listing.priced()) {
            continue;
         }

         ((List)byItem.computeIfAbsent(listing.item().key(), k -> new ArrayList())).add(listing.unitPrice());
         if (!listing.kind().isEmpty()) {
            ((List)byItem.computeIfAbsent(listing.item().key() + "@" + listing.kind(), k -> new ArrayList())).add(listing.unitPrice());
         }
      }

      Map<String, Flips.Asking> asking = new HashMap();
      byItem.forEach((key, prices) -> asking.put(key, Flips.Asking.of(prices)));
      return asking;
   }

   public static List<Flips.Candidate> candidates(Collection<Flips.Listing> listings, Bazaar bazaar, Config config) {
      Map<String, List<Flips.Listing>> byItem = new HashMap();

      for (Flips.Listing listing : listings) {
         if (listing.priced() && bazaar.get(listing.item().tag()) == null) {
            ((List)byItem.computeIfAbsent(listing.item().key(), k -> new ArrayList())).add(listing);
         }
      }

      List<Flips.Candidate> candidates = new ArrayList();

      for (List<Flips.Listing> group : byItem.values()) {
         if (group.size() >= 4 && !group.stream().anyMatch(listingx -> listingx.count() > 1)) {
            group.sort(Comparator.comparingDouble(Flips.Listing::unitPrice));
            Flips.Candidate candidate = new Flips.Candidate((Flips.Listing)group.get(0), ((Flips.Listing)group.get(1)).unitPrice());
            if (config.accepts(candidate.listing().price(), profit(candidate, candidate.nextLowest()))) {
               candidates.add(candidate);
            }
         }
      }

      candidates.sort(Comparator.comparingDouble((Flips.Candidate c) -> profit(c, c.nextLowest())).reversed());
      return candidates;
   }

   public static Flips.BinFlip confirm(Flips.Candidate candidate, Flips.Average sales, Config config) {
      if (sales != null && !(sales.median() <= 0.0) && !(sales.salesPerDay() < config.minSalesPerDay)) {
         double sellFor = Math.min(candidate.nextLowest(), sales.median());
         double profit = profit(candidate, sellFor);
         return !config.accepts(candidate.listing().price(), profit) ? null : new Flips.BinFlip(candidate.listing(), sellFor, profit, sales.salesPerDay());
      } else {
         return null;
      }
   }

   private static double profit(Flips.Candidate candidate, double unitSellPrice) {
      Flips.Listing listing = candidate.listing();
      return Fees.afterFees(unitSellPrice * listing.count()) - listing.price();
   }

   /** What selling one brings in, and how many sell a day. */
   public interface Sales {
      Flips.Average of(String id);
   }

   public static List<Flips.CraftFlip> crafts(Collection<bazaarhelper.Recipe> recipes, PriceBook book, Sales sales, Config config) {
      List<Flips.CraftFlip> flips = new ArrayList<>();

      for (bazaarhelper.Recipe recipe : recipes) {
         String id = recipe.output();
         Flips.Average sold = book.bazaar().get(id) != null ? null : sales.of(id);
         double asking = book.market().getOrDefault(id, 0.0);
         if (sold == null || sold.salesPerDay() < config.minSalesPerDay || asking <= 0.0) {
            continue;
         }

         double cost = 0.0;
         List<String> parts = new ArrayList<>();
         for (Map.Entry<String, Integer> part : recipe.ingredients().entrySet()) {
            double each = book.price(part.getKey());
            if (each <= 0.0) {
               cost = 0.0;
               break;
            }

            cost += each * part.getValue();
            parts.add(part.getValue() + "x " + part.getKey().toLowerCase().replace('_', ' ') + " (" + Coins.format(each * part.getValue()) + ")");
         }

         cost /= Math.max(1, recipe.count());
         double sellFor = Math.min(asking, sold.median()), profit = Fees.afterFees(sellFor) - cost;
         if (cost > 0.0 && parts.size() == recipe.ingredients().size() && config.accepts(cost, profit)) {
            flips.add(new Flips.CraftFlip(id, bazaarhelper.BazaarData.displayName(id), cost, sellFor, profit, sold.salesPerDay(), String.join("\n", parts),
                  recipe.requires() == null ? "" : recipe.requires()));
         }
      }

      flips.sort(Comparator.comparingDouble(Flips.CraftFlip::profit).reversed());
      return List.copyOf(flips.subList(0, Math.min(flips.size(), config.maxResults)));
   }

   public record Asking(double lowest, double ceiling) {
      public static Flips.Asking of(List<Double> prices) {
         if (prices.isEmpty()) {
            return null;
         }

         List<Double> sorted = new ArrayList(prices);
         sorted.sort(null);
         double ceiling = sorted.size() >= 3 ? (Double)sorted.get(2) : (Double)sorted.get(sorted.size() - 1) * 1.5;
         return new Flips.Asking((Double)sorted.get(0), ceiling);
      }
   }

   /** Cheapest listing by price list name. */
   public static Map<String, Double> cheapest(Collection<Flips.Listing> listings) {
      Map<String, Double> cheapest = new HashMap<>();
      for (Flips.Listing listing : listings) {
         for (String name : listing.item().listNames(listing.kind())) {
            cheapest.merge(name, listing.unitPrice(), Math::min);
         }
      }

      return cheapest;
   }

   public record Average(double average, double median, double salesPerDay) {
      public Double reliableMedian() {
         return this.salesPerDay >= 0.99 && this.median > 0.0 ? this.median : null;
      }

      public static Flips.Average parse(JsonObject json) {
         return new Flips.Average(SkyItem.number(json, "avgPrice"), SkyItem.number(json, "medianPrice"), SkyItem.number(json, "salesPerDay"));
      }
   }

   public record BinFlip(Flips.Listing listing, double sellFor, double profit, double salesPerDay) {
   }

   public record Candidate(Flips.Listing listing, double nextLowest) {
   }

   public record CraftFlip(String itemId, String name, double cost, double sellFor, double profit, double salesPerDay, String ingredients, String requirement) {
   }

   public record Listing(String uuid, String name, SkyItem item, double price, int count, long end, String kind, boolean priced) {
      public double unitPrice() {
         return this.price / this.count;
      }
   }
}
