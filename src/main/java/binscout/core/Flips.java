package binscout.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.time.Instant;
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

   public static Double lowAverage(JsonArray history, long now) {
      long window = 21600000L;
      Map<Long, List<Double>> windows = new HashMap();
      List<Double> all = new ArrayList();

      for (JsonElement element : history) {
         JsonObject hour = element.getAsJsonObject();
         String text = SkyItem.string(hour, "time");
         long time = Instant.parse(text.endsWith("Z") ? text : text + "Z").toEpochMilli();
         double min = SkyItem.number(hour, "min");
         if (!(min <= 0.0) && time > now - 12L * window) {
            ((List)windows.computeIfAbsent((now - time) / window, k -> new ArrayList())).add(min);
            all.add(min);
         }
      }

      if (all.isEmpty()) {
         return null;
      }

      all.sort(null);
      double normal = (Double)all.get((all.size() - 1) / 2);
      return windows.values()
         .stream()
         .mapToDouble(
            prices -> prices.stream().mapToDouble(Double::doubleValue).filter(price -> price >= normal / 2.0 && price <= normal * 2.0).min().orElse(0.0)
         )
         .filter(low -> low > 0.0)
         .average()
         .orElse(normal);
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
               JsonElement bytes = auction.get("item_bytes");
               String encoded = bytes.isJsonObject() ? SkyItem.string(bytes.getAsJsonObject(), "data") : bytes.getAsString();
               JsonObject stack = NbtJson.decode(encoded).getAsJsonArray("i").get(0).getAsJsonObject();
               SkyItem item = SkyItem.of(SkyItem.object(SkyItem.object(stack, "tag"), "ExtraAttributes"));
               double price = SkyItem.number(auction, "starting_bid");
               if (item != null && item.hasAuctionPrice() && !(price <= 0.0)) {
                  listings.add(
                     new Flips.Listing(
                        SkyItem.string(auction, "uuid"),
                        SkyItem.string(auction, "item_name"),
                        item.light(),
                        price,
                        Math.max(1, SkyItem.integer(stack, "Count")),
                        (long)SkyItem.number(auction, "end")
                     )
                  );
               }
            } catch (Exception var13) {
            }
         }
      }

      return listings;
   }

   public static Map<String, Flips.Asking> askingPrices(Collection<Flips.Listing> listings) {
      Map<String, List<Double>> byItem = new HashMap();

      for (Flips.Listing listing : listings) {
         ((List)byItem.computeIfAbsent(listing.item().key(), k -> new ArrayList())).add(listing.unitPrice());
      }

      Map<String, Flips.Asking> asking = new HashMap();
      byItem.forEach((key, prices) -> asking.put(key, Flips.Asking.of(prices)));
      return asking;
   }

   public static List<Flips.Candidate> candidates(Collection<Flips.Listing> listings, Bazaar bazaar, Config config) {
      Map<String, List<Flips.Listing>> byItem = new HashMap();

      for (Flips.Listing listing : listings) {
         if (bazaar.get(listing.item().tag()) == null) {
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

   public static List<Flips.CraftFlip> crafts(JsonArray crafts, Bazaar bazaar, Config config) {
      List<Flips.CraftFlip> flips = new ArrayList();

      for (JsonElement element : crafts) {
         JsonObject craft = element.getAsJsonObject();
         String id = SkyItem.string(craft, "itemId");
         double cost = SkyItem.number(craft, "craftCost");
         double sales = SkyItem.number(craft, "volume");
         double sellFor = Math.min(SkyItem.number(craft, "sellPrice"), SkyItem.number(craft, "median"));
         if (!(cost <= 0.0) && !(sellFor <= 0.0) && !(sales < config.minSalesPerDay) && bazaar.get(id) == null) {
            double profit = Fees.afterFees(sellFor) - cost;
            if (config.accepts(cost, profit)) {
               flips.add(new Flips.CraftFlip(id, SkyItem.string(craft, "itemName"), cost, sellFor, profit, sales, ingredients(craft), requirement(craft)));
            }
         }
      }

      flips.sort(Comparator.comparingDouble(Flips.CraftFlip::profit).reversed());
      return flips.subList(0, Math.min(flips.size(), config.maxResults));
   }

   private static String ingredients(JsonObject craft) {
      List<String> parts = new ArrayList();
      JsonElement var3 = craft.get("ingredients");
      if (var3 instanceof JsonArray) {
         for (JsonElement element : (JsonArray)var3) {
            JsonObject part = element.getAsJsonObject();
            parts.add(
               SkyItem.integer(part, "count")
                  + "x "
                  + SkyItem.string(part, "itemId").toLowerCase().replace('_', ' ')
                  + " ("
                  + Coins.format(SkyItem.number(part, "cost"))
                  + ")"
            );
         }
      }

      return String.join("\n", parts);
   }

   private static String requirement(JsonObject craft) {
      for (String field : new String[]{"reqCollection", "reqSlayer"}) {
         JsonObject need = SkyItem.object(craft, field);
         if (need.size() > 0) {
            return SkyItem.string(need, "name") + " " + SkyItem.string(need, "level");
         }
      }

      return "";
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

   public record Listing(String uuid, String name, SkyItem item, double price, int count, long end) {
      double unitPrice() {
         return this.price / this.count;
      }
   }
}
