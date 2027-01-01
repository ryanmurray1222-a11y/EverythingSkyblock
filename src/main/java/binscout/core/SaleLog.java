package binscout.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** Sales this mod has seen, in six hour blocks. Only item names and prices are kept, never who bought or sold. */
public final class SaleLog {
   private static final long BLOCK = 21600000L, KEEP = 7L * 86400000L;
   private static final int SAMPLES = 15, ENOUGH_SALES = 3, ENOUGH_MINUTES = 30;

   public static final class Block {
      public int count;
      public List<Long> prices = new ArrayList<>();
   }

   /** Item -> block -> sales in it. */
   public Map<String, Map<Long, Block>> items = new HashMap<>();
   /** Block -> how long the mod was watching. */
   public Map<Long, Long> watched = new HashMap<>();

   public synchronized void watched(long millis, long now) {
      this.watched.merge(now / BLOCK, millis, Long::sum);
   }

   public synchronized void sold(String key, double price, long now) {
      Block block = this.items.computeIfAbsent(key, k -> new HashMap<>()).computeIfAbsent(now / BLOCK, k -> new Block());
      block.count++;
      // an even sample once there are many
      if (block.prices.size() < SAMPLES) {
         block.prices.add(Math.round(price));
      } else {
         int at = ThreadLocalRandom.current().nextInt(block.count);
         if (at < SAMPLES) {
            block.prices.set(at, Math.round(price));
         }
      }
   }

   /** Median price and sales per day from the last days, or null if there's too little to go by. */
   public synchronized Flips.Average average(String key, int days, long now) {
      Map<Long, Block> blocks = this.items.get(key);
      long from = (now - days * 86400000L) / BLOCK;
      long millis = this.watched.entrySet().stream().filter(e -> e.getKey() > from).mapToLong(Map.Entry::getValue).sum();
      if (blocks == null || millis < ENOUGH_MINUTES * 60000L) {
         return null;
      }

      int count = 0;
      double sum = 0.0;
      List<Long> prices = new ArrayList<>();
      for (Map.Entry<Long, Block> e : blocks.entrySet()) {
         if (e.getKey() > from) {
            count += e.getValue().count;
            prices.addAll(e.getValue().prices);
         }
      }

      if (count < ENOUGH_SALES || prices.isEmpty()) {
         return null;
      }

      prices.sort(null);
      for (long price : prices) {
         sum += price;
      }
      return new Flips.Average(sum / prices.size(), prices.get((prices.size() - 1) / 2), count / (millis / 86400000.0));
   }

   public synchronized long minutesWatched() {
      return this.watched.values().stream().mapToLong(Long::longValue).sum() / 60000L;
   }

   public synchronized void forgetOld(long now) {
      long from = (now - KEEP) / BLOCK;
      this.watched.keySet().removeIf(block -> block < from);
      this.items.values().forEach(blocks -> blocks.keySet().removeIf(block -> block < from));
      this.items.values().removeIf(Map::isEmpty);
   }
}
