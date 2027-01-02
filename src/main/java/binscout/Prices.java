package binscout;

import binscout.core.Bazaar;
import binscout.core.Config;
import binscout.core.Flips;
import binscout.core.PriceBook;
import binscout.core.SkyItem;
import bazaarhelper.BazaarData;
import bazaarhelper.BazaarProduct;
import bazaarhelper.Recipe;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

final class Prices {
   private static final int ENOUGH_LISTINGS = 5;
   /** Estimates from what's for sale, for the auction list they were made from. */
   private static volatile Map<String, Flips.Listing> estimatedFrom = Map.of();
   private static volatile Map<String, List<Double>> unitPrices = Map.of();
   private static final AtomicBoolean SEARCHING = new AtomicBoolean();
   private static volatile Prices.Converted converted = new Prices.Converted(Map.of(), Bazaar.EMPTY);
   private static final ExecutorService SEARCHES = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("binscout-search").factory());

   private Prices() {
   }

   /** Never downloads or blocks, because tooltips call it. */
   static Prices.Snapshot peek(SkyItem item) {
      String key = item.key();
      boolean auction = item.hasAuctionPrice() && bazaar().get(item.tag()) == null;
      Flips.Asking lowest = auction ? AuctionData.asking(key) : null;
      Double average = null, maxed = null;
      if (auction) {
         Flips.Average usual = AuctionData.sales(key + (item.isPet() ? "@new" : "@clean"));
         average = usual == null ? null : usual.reliableMedian();
         if (item.isPet()) {
            Flips.Average sold = AuctionData.sales(key + "@max");
            Flips.Asking asked = AuctionData.asking(key + "@max");
            maxed = sold != null && sold.reliableMedian() != null ? sold.reliableMedian() : asked == null ? null : asked.lowest();
         }
      }

      return new Prices.Snapshot(lowest, maxed, average, book(), !BazaarData.tried() || auction && !AuctionData.ready());
   }

   private static PriceBook book() {
      return new PriceBook(bazaar(), AuctionData.market());
   }

   /** What it usually sells for: from the sales this mod saw, or an estimate from everything for sale if there aren't enough yet. */
   private static Flips.Average average(SkyItem item, Config config) {
      Flips.Average own = AuctionData.sales(item.key());
      return own != null || !config.estimateFromListings ? own : estimate(item.key());
   }

   /** Sellers ask for more than they get, so this is the middle of the cheaper half, less a tenth. */
   private static Flips.Average estimate(String key) {
      Map<String, Flips.Listing> now = AuctionData.listings();
      if (now != estimatedFrom) {
         Map<String, List<Double>> prices = new HashMap<>();
         for (Flips.Listing l : now.values()) {
            prices.computeIfAbsent(l.item().key(), k -> new ArrayList<>()).add(l.unitPrice());
         }
         prices.values().forEach(list -> list.sort(null));
         unitPrices = prices;
         estimatedFrom = now;
      }

      List<Double> asked = unitPrices.getOrDefault(key, List.of());
      if (asked.size() < ENOUGH_LISTINGS) {
         return null;
      }

      // leave out the cheapest: that's usually the one being checked
      List<Double> cheaper = asked.subList(1, 1 + (asked.size() + 1) / 2);
      double price = cheaper.get(cheaper.size() / 2) * 0.9;
      // how fast it sells isn't known
      return new Flips.Average(price, price, Double.NaN);
   }

   /** Bazaar Helper's prices, in the shape BinScout's calculations use. */
   private static Bazaar bazaar() {
      Map<String, BazaarProduct> latest = BazaarData.latest();
      Prices.Converted known = converted;
      if (latest != known.source()) {
         Map<String, Bazaar.Price> prices = new HashMap<>();
         latest.forEach((id, product) -> prices.put(id, new Bazaar.Price(product.instantBuy(), product.instantSell())));
         known = new Prices.Converted(latest, new Bazaar(prices));
         converted = known;
      }

      return known.bazaar();
   }

   static <T> boolean search(Prices.Search<T> search, Prices.Result<T> result) {
      if (!SEARCHING.compareAndSet(false, true)) {
         return false;
      }

      SEARCHES.execute(() -> {
         T value = null;
         String error = null;

         try {
            value = search.run();
         } catch (Exception e) {
            Throwable cause = e instanceof ExecutionException && e.getCause() != null ? e.getCause() : e;
            error = cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
         } finally {
            SEARCHING.set(false);
         }

         result.done(value, error);
      });
      return true;
   }

   /** Waits until the auction list and bazaar are at most about a minute old. */
   static Map<String, Flips.Listing> listings() throws IOException, InterruptedException {
      BazaarData.await();
      if (bazaar().prices().isEmpty()) {
         throw new IOException("Bazaar prices did not load, try again in a minute");
      }

      AuctionData.update();
      return AuctionData.listings();
   }

   static List<Flips.BinFlip> binFlips(Config config) throws Exception {
      return evaluate(listings().values(), config);
   }

   static List<Flips.BinFlip> evaluate(Collection<Flips.Listing> listings, Config config) {
      List<Flips.BinFlip> flips = new ArrayList<>();

      for (Flips.Candidate candidate : Flips.candidates(listings, bazaar(), config)) {
         SkyItem item = candidate.listing().item();
         Flips.Average usual = average(item, config);
         Flips.BinFlip flip = Flips.confirm(candidate, usual, config);
         Flips.Average plain = flip == null ? null : AuctionData.sales(item.key() + (item.isPet() ? "@new" : "@clean"));
         // upgraded ones pull the usual price up, so check what plain ones go for too
         if (plain != null) {
            flip = Flips.confirm(candidate, new Flips.Average(plain.average(), Math.min(plain.median(), usual.median()), usual.salesPerDay()), config);
         }

         if (flip != null) {
            flips.add(flip);
         }
      }

      flips.sort(Comparator.comparingDouble(Flips.BinFlip::profit).reversed());
      return List.copyOf(flips.subList(0, Math.min(flips.size(), config.maxResults)));
   }

   /** Needs sales this mod has seen itself, so the list starts empty and grows. */
   static List<Flips.CraftFlip> craftFlips(Config config) throws IOException, InterruptedException {
      listings();
      return Flips.crafts(Recipe.all(), book(), AuctionData::average, config);
   }

   private record Converted(Map<String, BazaarProduct> source, Bazaar bazaar) {
   }

   interface Result<T> {
      void done(T value, String error);
   }

   interface Search<T> {
      T run() throws Exception;
   }

   record Snapshot(Flips.Asking asking, Double maxedPet, Double average, PriceBook book, boolean loading) {
   }
}
