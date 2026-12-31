package binscout;

import binscout.core.Config;
import binscout.core.Flips;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class LiveFlips implements Runnable {
   private static final long CYCLE = 60000L;
   private static final long FULL_SCAN = 1800000L;
   private static final long CRAFTS = 300000L;
   private static final int LOOKUPS = 12;
   private static final int MAX_ALERTS = 3;
   private static volatile List<Flips.BinFlip> flips = List.of();
   private static volatile List<Flips.CraftFlip> crafts = List.of();
   private static volatile long updated;
   private static volatile String problem;
   private static volatile long activeUntil;
   private final Supplier<Config> config;
   private final Consumer<Flips.BinFlip> alert;
   private final Set<String> alerted = new HashSet();
   private Map<String, Flips.Listing> listings = new HashMap();
   private long lastFull;
   private long lastCrafts;

   private LiveFlips(Supplier<Config> config, Consumer<Flips.BinFlip> alert) {
      this.config = config;
      this.alert = alert;
   }

   static void start(Supplier<Config> config, Consumer<Flips.BinFlip> alert) {
      Thread.ofPlatform().daemon().name("binscout-live").start(new LiveFlips(config, alert));
   }

   static void keepActive() {
      activeUntil = System.currentTimeMillis() + 5000L;
   }

   static List<Flips.BinFlip> flips() {
      return flips;
   }

   static List<Flips.CraftFlip> crafts() {
      return crafts;
   }

   static String status() {
      if (problem != null) {
         return problem;
      }

      if (updated == 0L) {
         return "scanning...";
      }

      long seconds = (System.currentTimeMillis() - updated) / 1000L;
      return seconds < 90L ? seconds + "s ago" : seconds / 60L + "m ago";
   }

   public void run() {
      try {
         while (true) {
            Config settings = (Config)this.config.get();
            if (System.currentTimeMillis() >= activeUntil || !settings.panel && !settings.alerts) {
               Thread.sleep(1000L);
            } else {
               try {
                  this.update(settings);
                  problem = null;
               } catch (IOException | RuntimeException e) {
                  problem = "update failed, retrying";
               }

               Thread.sleep(60000L);
            }
         }
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
      }
   }

   private void update(Config settings) throws IOException, InterruptedException {
      long now = System.currentTimeMillis();
      if (now - this.lastFull > 1800000L) {
         this.listings = Prices.scan();
         this.lastFull = now;
      } else {
         Prices.refresh(this.listings);
      }

      List<Flips.BinFlip> found = Prices.evaluate(this.listings.values(), settings, 12);
      flips = found;
      updated = System.currentTimeMillis();
      if (now - this.lastCrafts > 300000L) {
         crafts = Prices.craftFlips(settings);
         this.lastCrafts = now;
      }

      this.alerted.retainAll(this.listings.keySet());
      if (settings.alerts) {
         int sent = 0;

         for (Flips.BinFlip flip : found) {
            if (flip.profit() < settings.alertProfit || sent >= 3) {
               break;
            }

            if (this.alerted.add(flip.listing().uuid())) {
               this.alert.accept(flip);
               sent++;
            }
         }
      }
   }

   static LiveFlips forTest(Supplier<Config> config, Consumer<Flips.BinFlip> alert) {
      return new LiveFlips(config, alert);
   }

   void updateForTest() throws Exception {
      this.update((Config)this.config.get());
   }
}
