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
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

final class Prices {
   private static final int MAX_CHECKS = 25;
   /** Only what SkyCofl answered. */
   private static final Map<String, Prices.Cached<Flips.Average>> AVERAGES = new ConcurrentHashMap<>();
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

   /** What it usually sells for: from the sales this mod saw, or from SkyCofl if that's on and there aren't enough yet. */
   private static Flips.Average average(SkyItem item, Config config) {
      Flips.Average own = AuctionData.sales(item.key());
      if (own != null || !config.useSkyCofl) {
         return own;
      }

      Prices.Cached<Flips.Average> known = AVERAGES.get(item.key());
      if (known != null && known.fresh()) {
         return known.value();
      }

      try {
         String filter = item.filter().isEmpty() ? "" : "&" + item.filter().replace(" ", "%20");
         String url = Api.COFL + "item/price/" + URLEncoder.encode(item.tag(), StandardCharsets.UTF_8) + "/analysis?days=3" + filter;
         Flips.Average average = Flips.Average.parse(Api.get(url).getAsJsonObject());
         AVERAGES.put(item.key(), new Prices.Cached<>(average, in(1200000L)));
         return average;
      } catch (IOException | RuntimeException e) {
         AVERAGES.put(item.key(), new Prices.Cached<>(known == null ? null : known.value(), in(60000L)));
         return null;
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         return null;
      }
   }

   private static boolean known(SkyItem item, Config config) {
      Prices.Cached<Flips.Average> asked = AVERAGES.get(item.key());
      return !config.useSkyCofl || asked != null && asked.fresh() || AuctionData.sales(item.key()) != null;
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

   private static long in(long millis) {
      return System.currentTimeMillis() + millis;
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
      return evaluate(listings().values(), config, MAX_CHECKS);
   }

   /** lookups: how many items SkyCofl may be asked about. */
   static List<Flips.BinFlip> evaluate(Collection<Flips.Listing> listings, Config config, int lookups) {
      List<Flips.BinFlip> flips = new ArrayList<>();

      for (Flips.Candidate candidate : Flips.candidates(listings, bazaar(), config)) {
         SkyItem item = candidate.listing().item();
         if (!known(item, config) && lookups-- <= 0) {
            continue;
         }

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

   private record Cached<T>(T value, long expires) {
      boolean fresh() {
         return System.currentTimeMillis() < this.expires;
      }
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
