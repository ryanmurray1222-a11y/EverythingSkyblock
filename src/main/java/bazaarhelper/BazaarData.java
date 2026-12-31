package bazaarhelper;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.zip.GZIPInputStream;

public final class BazaarData {
   private static final String BAZAAR_URL = "https://api.hypixel.net/v2/skyblock/bazaar";
   private static final String ITEMS_URL = "https://api.hypixel.net/v2/resources/skyblock/items";
   private static final long REFRESH_MILLIS = 60000L;
   private static final long REFRESH_WITH_ORDERS_MILLIS = 15000L;
   private static final long STALE_MILLIS = 300000L;
   private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10L)).build();
   private static final AtomicBoolean BUSY = new AtomicBoolean();
   private static volatile Map<String, BazaarProduct> products = Map.of();
   private static volatile Map<String, String> itemNames = Map.of();
   private static volatile Map<String, String> idsByName = Map.of();
   private static volatile long pricesFrom;
   private static final AtomicBoolean NEW_PRICES = new AtomicBoolean();
   private static volatile List<Flip> flips = List.of();
   private static volatile List<CraftFlip> crafts = List.of();
   private static final PriceTrends TRENDS = new PriceTrends();
   private static final FlipAlerts ALERTS = new FlipAlerts();
   private static final AtomicReference<FlipAlerts.Alert> PENDING_ALERT = new AtomicReference();
   private static volatile long lastAttempt;
   private static volatile long lastSuccess;
   private static volatile boolean tried;

   private BazaarData() {
   }

   public static void refreshIfDue(boolean var0) {
      long var1 = System.currentTimeMillis();
      if (var1 - lastAttempt >= (var0 ? 15000L : 60000L) && BUSY.compareAndSet(false, true)) {
         lastAttempt = var1;
         if (itemNames.isEmpty()) {
            download("https://api.hypixel.net/v2/resources/skyblock/items", BazaarParser::parseItemNames).thenAccept(var0x -> {
               itemNames = var0x;
               indexNames();
            }).exceptionally(var0x -> {
               BazaarHelper.LOGGER.warn("Could not download item names, using IDs instead", var0x);
               return null;
            });
         }

         download("https://api.hypixel.net/v2/skyblock/bazaar", BazaarParser::parseBazaar).thenAccept(BazaarData::update).whenComplete((var0x, var1x) -> {
            if (var1x != null) {
               BazaarHelper.LOGGER.warn("Could not download bazaar prices", var1x);
            }

            tried = true;
            BUSY.set(false);
         });
      }
   }

   /**
    * The last prices that loaded, even if they are old. BinScout reads the bazaar from here.
    * Every refresh replaces the map, so comparing it with == tells whether there are new prices.
    */
   public static Map<String, BazaarProduct> latest() {
      return products;
   }

   /** True once the first download has finished, whether it worked or not. */
   public static boolean tried() {
      return tried;
   }

   /** Waits for prices that are at most a minute old. Never call this on the game thread. */
   public static void await() throws InterruptedException {
      if (System.currentTimeMillis() - lastSuccess >= REFRESH_MILLIS) {
         refreshIfDue(true);
         long deadline = System.currentTimeMillis() + 30000L;

         while (BUSY.get() && System.currentTimeMillis() < deadline) {
            Thread.sleep(50L);
         }
      }
   }

   private static void update(BazaarParser.Prices var0) {
      Map<String, BazaarProduct> var1 = var0.products();
      long var2 = System.currentTimeMillis();
      products = var1;
      pricesFrom = var0.time();
      indexNames();
      lastSuccess = var2;
      TRENDS.record(var1.values(), var2);
      recalculateFlips();
      FlipAlerts.Alert var4 = ALERTS.check(flips, crafts, TRENDS, Config.get(), var2);
      if (var4 != null) {
         PENDING_ALERT.set(var4);
      }

      NEW_PRICES.set(true);
   }

   private static synchronized void indexNames() {
      Map<String, String> var0 = new HashMap<>();

      for (String var2 : products.keySet()) {
         var0.put(displayName(var2), var2);
      }

      idsByName = var0;
   }

   public static String idForName(String var0) {
      String var1 = (String)idsByName.get(var0);
      if (var1 != null) {
         return var1;
      }

      for (String var3 : Names.guessIds(var0)) {
         if (products.containsKey(var3)) {
            return var3;
         }
      }

      return null;
   }

   public static boolean takeNewPrices() {
      return NEW_PRICES.getAndSet(false);
   }

   public static long pricesFrom() {
      return pricesFrom;
   }

   public static void recalculateFlips() {
      flips = FlipFinder.find(products.values(), Config.get());
      crafts = CraftFinder.find(products, Recipe.all(), Config.get());
   }

   public static FlipAlerts.Alert takeAlert() {
      return (FlipAlerts.Alert)PENDING_ALERT.getAndSet(null);
   }

   public static PriceTrends trends() {
      return TRENDS;
   }

   public static List<CraftFlip> crafts() {
      return isFresh() ? crafts : List.of();
   }

   public static BazaarProduct product(String var0) {
      return isFresh() ? (BazaarProduct)products.get(var0) : null;
   }

   public static List<Flip> flips() {
      return isFresh() ? flips : List.of();
   }

   public static boolean isFresh() {
      return System.currentTimeMillis() - lastSuccess < 300000L;
   }

   public static String displayName(String var0) {
      String var1 = (String)itemNames.get(var0);
      return var1 != null ? var1 : Names.fromId(var0);
   }

   private static <T> CompletableFuture<T> download(String var0, Function<Reader, T> var1) {
      HttpRequest var2 = HttpRequest.newBuilder(URI.create(var0))
         .timeout(Duration.ofSeconds(30L))
         .header("Accept-Encoding", "gzip")
         .header("User-Agent", "BazaarHelper Minecraft mod")
         .build();
      return HTTP.sendAsync(var2, BodyHandlers.ofInputStream()).thenApplyAsync(var2x -> {
         try {
            InputStream var3 = (InputStream)var2x.body();

            T var6;
            try {
               if (var2x.statusCode() != 200) {
                  throw new IOException("HTTP " + var2x.statusCode() + " from " + var0);
               }

               boolean var4 = ((String)var2x.headers().firstValue("Content-Encoding").orElse("")).equalsIgnoreCase("gzip");
               InputStreamReader var5 = new InputStreamReader((InputStream)(var4 ? new GZIPInputStream(var3) : var3), StandardCharsets.UTF_8);

               try {
                  var6 = var1.apply(var5);
               } catch (Throwable var10) {
                  try {
                     var5.close();
                  } catch (Throwable var9) {
                     var10.addSuppressed(var9);
                  }

                  throw var10;
               }

               var5.close();
            } catch (Throwable var11) {
               if (var3 != null) {
                  try {
                     var3.close();
                  } catch (Throwable var8) {
                     var11.addSuppressed(var8);
                  }
               }

               throw var11;
            }

            if (var3 != null) {
               var3.close();
            }

            return var6;
         } catch (IOException var12) {
            throw new UncheckedIOException(var12);
         }
      });
   }
}
