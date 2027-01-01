package binscout;

import binscout.core.Flips;
import binscout.core.SaleLog;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Every BIN on the auction house, from Hypixel's public API, for the whole mod. The full list is downloaded every half hour.
 * In between, once a minute, only what's new and what was sold.
 */
public final class AuctionData {
   private static final String API = "https://api.hypixel.net/v2/skyblock/";
   private static final long MINUTE = 60000L, FULL = 30L * MINUTE;
   private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("binscout_sales.json");
   private static final ExecutorService PAGES = Executors.newFixedThreadPool(4, Thread.ofPlatform().daemon().name("binscout-page-", 0L).factory());

   private static final SaleLog LOG = load();
   private static final Set<String> COUNTED = new LinkedHashSet<>();
   private static Map<String, Flips.Listing> byId = new HashMap<>();
   private static volatile Map<String, Flips.Listing> listings = Map.of();
   private static volatile Map<String, Flips.Asking> asking = Map.of();
   private static volatile Map<String, Double> market = Map.of();
   private static volatile String problem = "not started";
   private static volatile long wantedUntil;
   private static long lastFull, lastUpdate, lastSales, lastSave;
   private static boolean running;

   private AuctionData() {
   }

   /** Call every tick while prices are wanted. The downloads run on their own thread and stop soon after the calls do. */
   public static void tick() {
      wantedUntil = System.currentTimeMillis() + 5000L;
      if (!running) {
         running = true;
         Thread.ofPlatform().daemon().name("binscout-auctions").start(AuctionData::run);
      }
   }

   private static void run() {
      try {
         while (true) {
            if (System.currentTimeMillis() < wantedUntil) {
               try {
                  update();
               } catch (IOException | RuntimeException e) {
                  problem = "update failed: " + e.getMessage();
                  Thread.sleep(15000L);
               }
            }

            Thread.sleep(1000L);
         }
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
      }
   }

   /** Brings everything up to date if the last time was about a minute ago. Waits for the downloads. */
   static synchronized void update() throws IOException, InterruptedException {
      long now = System.currentTimeMillis();
      if (now - lastUpdate < 55000L) {
         return;
      }

      if (now - lastFull > FULL) {
         byId = everything();
         lastFull = now;
      } else {
         newest();
      }

      sold();
      publish(System.currentTimeMillis());
      lastUpdate = System.currentTimeMillis();
      problem = "";
      if (lastUpdate - lastSave > 5L * MINUTE) {
         save();
      }
   }

   private static JsonObject page(int page) throws IOException, InterruptedException {
      return Api.get(API + "auctions?page=" + page).getAsJsonObject();
   }

   private static Map<String, Flips.Listing> everything() throws IOException, InterruptedException {
      JsonObject first = page(0);
      int pages = first.get("totalPages").getAsInt(), failed = 0;
      List<Future<List<Flips.Listing>>> futures = new ArrayList<>();
      for (int i = 1; i < pages; i++) {
         int page = i;
         futures.add(PAGES.submit(() -> Flips.parsePage(page(page), System.currentTimeMillis())));
      }

      Map<String, Flips.Listing> found = new HashMap<>();
      Flips.parsePage(first, System.currentTimeMillis()).forEach(listing -> found.put(listing.uuid(), listing));
      for (Future<List<Flips.Listing>> future : futures) {
         try {
            future.get().forEach(listing -> found.put(listing.uuid(), listing));
         } catch (ExecutionException e) {
            failed++;
         }
      }

      if (failed > pages / 10) {
         throw new IOException("the auction list did not load fully");
      }

      return found;
   }

   /** The list starts with what changed last, so this stops at the first page that's mostly known. */
   private static void newest() throws IOException, InterruptedException {
      for (int i = 0; i < 5; i++) {
         List<Flips.Listing> page = Flips.parsePage(page(i), System.currentTimeMillis());
         int fresh = 0;
         for (Flips.Listing listing : page) {
            if (byId.put(listing.uuid(), listing) == null) {
               fresh++;
            }
         }

         if (fresh < page.size() * 0.8) {
            return;
         }
      }
   }

   private static void sold() throws IOException, InterruptedException {
      JsonObject ended = Api.get(API + "auctions_ended").getAsJsonObject();
      long now = System.currentTimeMillis();
      for (JsonElement element : ended.getAsJsonArray("auctions")) {
         byId.remove(element.getAsJsonObject().get("auction_id").getAsString());
      }

      Flips.record(ended, COUNTED, LOG, now);
      // each answer covers the last minute
      LOG.watched(Math.min(MINUTE, lastSales == 0L ? MINUTE : now - lastSales), now);
      lastSales = now;
      while (COUNTED.size() > 20000) {
         COUNTED.remove(COUNTED.iterator().next());
      }
   }

   private static void publish(long now) {
      byId.values().removeIf(listing -> listing.end() <= now);
      Map<String, Double> cheapest = Flips.cheapest(byId.values());
      // one silly listing shouldn't set the price when sales say otherwise
      cheapest.replaceAll((id, price) -> {
         Flips.Average usual = average(id);
         return usual != null && price > usual.median() * 3.0 ? usual.median() : price;
      });
      for (String key : List.copyOf(LOG.items.keySet())) {
         if (!key.contains(";") && !key.contains("@") && !cheapest.containsKey(key)) {
            Flips.Average usual = LOG.average(key, 7, now);
            if (usual != null) {
               cheapest.put(key, usual.median());
            }
         }
      }

      asking = Flips.askingPrices(byId.values());
      listings = Map.copyOf(byId);
      market = cheapest;
   }

   static Map<String, Flips.Listing> listings() {
      return listings;
   }

   static Flips.Asking asking(String key) {
      return asking.get(key);
   }

   /** Cheapest BINs. IDs as they are, pets like SCATHA;4 and SCATHA;4+100. A new map after every update. */
   public static Map<String, Double> market() {
      return market;
   }

   public static boolean ready() {
      return !market.isEmpty();
   }

   /** From sales this mod saw in the last three days, by item key. Null without enough of them. */
   static Flips.Average sales(String key) {
      return LOG.average(key, 3, System.currentTimeMillis());
   }

   private static final List<String> RARITIES = List.of("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC");

   /** The same by price list name, like FIGSTONE or AMMONITE;4. */
   public static Flips.Average average(String id) {
      if (!id.matches("[A-Z_]+;[0-5]")) {
         return sales(id);
      }

      int cut = id.indexOf(';');
      return sales("PET_" + id.substring(0, cut) + ";Rarity=" + RARITIES.get(id.charAt(cut + 1) - '0'));
   }

   public static String status() {
      return (problem.isEmpty() ? listings.size() + " BINs" : problem) + ", " + LOG.minutesWatched() + " min of sales recorded";
   }

   private static SaleLog load() {
      try {
         if (Files.exists(FILE)) {
            SaleLog saved = new Gson().fromJson(Files.readString(FILE), SaleLog.class);
            if (saved != null && saved.items != null && saved.watched != null) {
               saved.forgetOld(System.currentTimeMillis());
               return saved;
            }
         }
      } catch (IOException | RuntimeException e) {
         System.err.println("[BinScout] sales file: " + e);
      }

      return new SaleLog();
   }

   /** Also called when the game closes. */
   public static void save() {
      lastSave = System.currentTimeMillis();
      try {
         String json;
         synchronized (LOG) {
            LOG.forgetOld(lastSave);
            json = new Gson().toJson(LOG);
         }
         Path next = FILE.resolveSibling("binscout_sales.json.new");
         Files.writeString(next, json);
         Files.move(next, FILE, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      } catch (IOException | RuntimeException e) {
         System.err.println("[BinScout] sales save: " + e);
      }
   }
}
