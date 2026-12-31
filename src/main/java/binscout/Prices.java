package binscout;

import binscout.core.Bazaar;
import binscout.core.Config;
import binscout.core.Flips;
import binscout.core.PriceBook;
import bazaarhelper.BazaarData;
import bazaarhelper.BazaarProduct;
import binscout.core.SkyItem;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

final class Prices {
   private static final long MINUTE = 60000L;
   private static final int MAX_CHECKS = 25;
   private static final Map<String, Prices.Cached<Flips.Asking>> LOWEST = new ConcurrentHashMap();
   private static final Map<String, Prices.Cached<Flips.Average>> AVERAGES = new ConcurrentHashMap();
   private static final Map<String, Prices.Cached<Double>> USUAL = new ConcurrentHashMap();
   private static final Set<String> LOADING = ConcurrentHashMap.newKeySet();
   private static final AtomicBoolean SEARCHING = new AtomicBoolean();
   private static volatile Prices.Converted converted = new Prices.Converted(Map.of(), Bazaar.EMPTY);
   private static volatile Prices.Cached<Map<String, Double>> market = new Prices.Cached<>(Map.of(), 0L);
   private static final Set<String> LEVEL_200_PETS = Set.of("PET_GOLDEN_DRAGON", "PET_JADE_DRAGON", "PET_ROSE_DRAGON");
   private static final ThreadPoolExecutor LOOKUPS = new ThreadPoolExecutor(
      2, 2, 0L, TimeUnit.SECONDS, new LinkedBlockingDeque(6), Thread.ofPlatform().daemon().name("binscout-lookup-", 0L).factory()
   );
   private static final ExecutorService SEARCHES = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("binscout-search").factory());
   private static final ExecutorService PAGES = Executors.newFixedThreadPool(4, Thread.ofPlatform().daemon().name("binscout-page-", 0L).factory());

   private Prices() {
   }

   static Prices.Snapshot peek(SkyItem item) {
      String key = item.key();
      Bazaar bazaar = bazaar();
      Prices.Cached<Map<String, Double>> market = Prices.market;
      boolean onBazaar = bazaar.get(item.tag()) != null;
      boolean wantAuction = item.hasAuctionPrice() && !onBazaar && BazaarData.tried();
      Prices.Cached<Flips.Asking> lowest = (Prices.Cached<Flips.Asking>)LOWEST.get(key);
      Prices.Cached<Double> average = (Prices.Cached<Double>)USUAL.get(key);
      Prices.Cached<Double> maxed = (Prices.Cached<Double>)USUAL.get(maxedKey(item));
      boolean stale = !BazaarData.isFresh()
         || wantAuction
            && (
               !market.fresh() || lowest == null || !lowest.fresh() || average == null || !average.fresh() || item.isPet() && (maxed == null || !maxed.fresh())
            );
      if (stale && LOADING.add(key)) {
         try {
            LOOKUPS.execute(() -> {
               try {
                  load(item);
               } finally {
                  LOADING.remove(key);
               }
            });
         } catch (RejectedExecutionException e) {
            LOADING.remove(key);
         }
      }

      boolean loading = !BazaarData.tried() || wantAuction && (market.expires() == 0L || lowest == null || average == null || item.isPet() && maxed == null);
      return new Prices.Snapshot(
         lowest == null ? null : lowest.value(),
         maxed == null ? null : maxed.value(),
         average == null ? null : average.value(),
         new PriceBook(bazaar, market.value()),
         loading
      );
   }

   private static void load(SkyItem item) {
      try {
         BazaarData.await();
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         return;
      }

      if (item.hasAuctionPrice() && bazaar().get(item.tag()) == null) {
         refreshMarket();
         lowestBin(item);
         if (item.isPet()) {
            maxedPrice(item);
         }

         usualPrice(item);
      }
   }

   private static Double usualPrice(SkyItem item) {
      return remember(item.key(), () -> {
         String query = item.isPet() ? "days=3&PetLevel=1" : (item.isRune() ? "days=3" : "days=3&Clean=yes");
         Double price = median(item, query);
         return price != null ? price : Flips.lowAverage(Api.get(url("item/price/", item, "/history/week", "")).getAsJsonArray(), System.currentTimeMillis());
      });
   }

   private static Double maxedPrice(SkyItem item) {
      return remember(maxedKey(item), () -> {
         String level = "PetLevel=" + (LEVEL_200_PETS.contains(item.tag()) ? 200 : 100);
         Double price = median(item, "days=3&" + level);
         if (price != null) {
            return price;
         }

         Flips.Asking asking = asking(item, level);
         return asking == null ? null : asking.lowest();
      });
   }

   private static Double median(SkyItem item, String query) throws IOException, InterruptedException {
      return Flips.Average.parse(Api.get(url("item/price/", item, "/analysis", query)).getAsJsonObject()).reliableMedian();
   }

   private static Double remember(String key, Prices.Lookup lookup) {
      Prices.Cached<Double> known = (Prices.Cached<Double>)USUAL.get(key);
      if (known != null && known.fresh()) {
         return known.value();
      }

      try {
         Double price = lookup.run();
         USUAL.put(key, new Prices.Cached<>(price, in(1200000L)));
         return price;
      } catch (IOException | RuntimeException e) {
         USUAL.put(key, new Prices.Cached<>(known == null ? null : known.value(), in(60000L)));
         return null;
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         return null;
      }
   }

   private static String maxedKey(SkyItem item) {
      return item.key() + "@max";
   }

   private static void lowestBin(SkyItem item) {
      String key = item.key();
      Prices.Cached<Flips.Asking> known = (Prices.Cached<Flips.Asking>)LOWEST.get(key);
      if (known == null || !known.fresh()) {
         try {
            LOWEST.put(key, new Prices.Cached<>(asking(item, ""), in(120000L)));
         } catch (IOException | RuntimeException e) {
            LOWEST.put(key, new Prices.Cached<>(known == null ? null : known.value(), in(60000L)));
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
         }
      }
   }

   private static Flips.Asking asking(SkyItem item, String filter) throws IOException, InterruptedException {
      List<Double> prices = new ArrayList();

      for (JsonElement element : Api.get(url("auctions/tag/", item, "/active/bin", filter)).getAsJsonArray()) {
         JsonObject auction = element.getAsJsonObject();
         prices.add(auction.get("startingBid").getAsDouble() / Math.max(1, auction.get("count").getAsInt()));
      }

      return Flips.Asking.of(prices);
   }

   private static Flips.Average average(SkyItem item) {
      Prices.Cached<Flips.Average> known = (Prices.Cached<Flips.Average>)AVERAGES.get(item.key());
      if (known != null && known.fresh()) {
         return known.value();
      }

      try {
         Flips.Average average = Flips.Average.parse(Api.get(url("item/price/", item, "/analysis", "days=3")).getAsJsonObject());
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

   /** Bazaar Helper's prices, in the shape BinScout's calculations use. Never blocks, because tooltips call it. */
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

   private static synchronized void refreshMarket() {
      if (!market.fresh()) {
         try {
            market = new Prices.Cached<>(PriceBook.parseMarket(Api.get("https://sky.coflnet.com/api/prices/neu").getAsJsonObject()), in(600000L));
         } catch (IOException | RuntimeException e) {
            market = new Prices.Cached<>(market.value(), in(60000L));
         } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
         }
      }
   }

   private static long in(long millis) {
      return System.currentTimeMillis() + millis;
   }

   private static String url(String before, SkyItem item, String after, String query) {
      String tag = URLEncoder.encode(item.tag(), StandardCharsets.UTF_8);
      String joined = query + (!query.isEmpty() && !item.filter().isEmpty() ? "&" : "") + item.filter().replace(" ", "%20");
      return "https://sky.coflnet.com/api/" + before + tag + after + (joined.isEmpty() ? "" : "?" + joined);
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
            Throwable cause = (Throwable)(e instanceof ExecutionException && e.getCause() != null ? e.getCause() : e);
            error = cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
         } finally {
            SEARCHING.set(false);
         }

         result.done(value, error);
      });
      return true;
   }

   static List<Flips.BinFlip> binFlips(Config config) throws Exception {
      return evaluate(scan().values(), config, 25);
   }

   static Map<String, Flips.Listing> scan() throws IOException, InterruptedException {
      requireBazaar();
      JsonObject first = Api.get("https://api.hypixel.net/v2/skyblock/auctions?page=0").getAsJsonObject();
      int pages = first.get("totalPages").getAsInt();
      List<Future<List<Flips.Listing>>> futures = new ArrayList();

      for (int i = 1; i < pages; i++) {
         int page = i;
         futures.add(
            PAGES.submit(
               () -> Flips.parsePage(Api.get("https://api.hypixel.net/v2/skyblock/auctions?page=" + page).getAsJsonObject(), System.currentTimeMillis())
            )
         );
      }

      Map<String, Flips.Listing> byId = new HashMap();

      for (Flips.Listing listing : Flips.parsePage(first, System.currentTimeMillis())) {
         byId.put(listing.uuid(), listing);
      }

      int failed = 0;

      for (Future<List<Flips.Listing>> future : futures) {
         try {
            for (Flips.Listing listing : future.get()) {
               byId.put(listing.uuid(), listing);
            }
         } catch (ExecutionException e) {
            failed++;
         }
      }

      if (failed > pages / 10) {
         throw new IOException("Hypixel's auction list did not load fully, try again in a minute");
      }

      if (failed == 0) {
         Flips.askingPrices(byId.values()).forEach((key, asking) -> LOWEST.put(key, new Prices.Cached<>(asking, in(120000L))));
      }

      return byId;
   }

   static void refresh(Map<String, Flips.Listing> listings) throws IOException, InterruptedException {
      requireBazaar();
      long now = System.currentTimeMillis();

      for (Flips.Listing listing : Flips.parsePage(Api.get("https://api.hypixel.net/v2/skyblock/auctions?page=0").getAsJsonObject(), now)) {
         listings.put(listing.uuid(), listing);
      }

      for (JsonElement ended : Api.get("https://api.hypixel.net/v2/skyblock/auctions_ended").getAsJsonObject().getAsJsonArray("auctions")) {
         listings.remove(ended.getAsJsonObject().get("auction_id").getAsString());
      }

      listings.values().removeIf(listing -> listing.end() <= now);
   }

   static List<Flips.BinFlip> evaluate(Collection<Flips.Listing> listings, Config config, int lookups) {
      List<Flips.BinFlip> flips = new ArrayList();

      for (Flips.Candidate candidate : Flips.candidates(listings, bazaar(), config)) {
         SkyItem item = candidate.listing().item();
         Prices.Cached<Flips.Average> known = (Prices.Cached<Flips.Average>)AVERAGES.get(item.key());
         if (known == null || !known.fresh()) {
            if (lookups <= 0) {
               continue;
            }

            lookups--;
         }

         Flips.BinFlip flip = Flips.confirm(candidate, average(item), config);
         if (flip != null) {
            Double usual = usualPrice(item);
            flip = usual == null ? null : Flips.confirm(candidate, new Flips.Average(usual, usual, flip.salesPerDay()), config);
         }

         if (flip != null) {
            flips.add(flip);
         }
      }

      flips.sort(Comparator.comparingDouble(Flips.BinFlip::profit).reversed());
      return List.copyOf(flips.subList(0, Math.min(flips.size(), config.maxResults)));
   }

   static List<Flips.CraftFlip> craftFlips(Config config) throws IOException, InterruptedException {
      requireBazaar();
      JsonArray crafts = Api.get("https://sky.coflnet.com/api/craft/profit").getAsJsonArray();
      return Flips.crafts(crafts, bazaar(), config);
   }

   private static void requireBazaar() throws IOException, InterruptedException {
      BazaarData.await();
      if (bazaar().prices().isEmpty()) {
         throw new IOException("Bazaar prices did not load, try again in a minute");
      }
   }

   private record Cached<T>(T value, long expires) {
      boolean fresh() {
         return System.currentTimeMillis() < this.expires;
      }
   }

   private record Converted(Map<String, BazaarProduct> source, Bazaar bazaar) {
   }

   private interface Lookup {
      Double run() throws IOException, InterruptedException;
   }

   interface Result<T> {
      void done(T var1, String var2);
   }

   interface Search<T> {
      T run() throws Exception;
   }

   record Snapshot(Flips.Asking asking, Double maxedPet, Double average, PriceBook book, boolean loading) {
   }
}
