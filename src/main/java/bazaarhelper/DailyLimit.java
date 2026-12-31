package bazaarhelper;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileAttribute;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DailyLimit {
   public static final double LIMIT = 1.5E10;
   private static final double MOST_PER_ORDER = 2.1474836E9F;
   private static final double WARN_AT = 0.8;
   private static final long DAY_MILLIS = 86400000L;
   private static final List<Pattern> COUNTED = List.of(BazaarChat.BUY_ORDER, BazaarChat.SELL_OFFER, BazaarChat.BOUGHT, BazaarChat.SOLD);
   private static final Gson GSON = new Gson();
   private final Path file;
   private DailyLimit.Saved saved = new DailyLimit.Saved();

   public DailyLimit(Path var1) {
      this.file = var1;
      this.load();
   }

   public double used(long var1) {
      return this.saved.day == day(var1) ? this.saved.used : 0.0;
   }

   public boolean isReached(long var1) {
      return this.used(var1) >= 1.5E10;
   }

   public static String untilReset(long var0) {
      long var2 = Math.ceilDiv(86400000L - Math.floorMod(var0, 86400000L), 60000L);
      return var2 / 60L + "h " + var2 % 60L + "m";
   }

   public void set(double var1, long var3) {
      this.saved.day = day(var3);
      this.saved.used = var1;
      this.save();
   }

   public String onChat(String var1, long var2) {
      String var4 = BazaarChat.clean(var1);
      if (var4 == null) {
         return null;
      }

      double var5 = this.used(var2);
      double var7 = var5;
      if (BazaarChat.LIMIT_REACHED.matcher(var4).find()) {
         var7 = Math.max(var5, 1.5E10);
      } else {
         for (Pattern var10 : COUNTED) {
            Matcher var11 = var10.matcher(var4);
            if (var11.find()) {
               var7 += Math.clamp(BazaarChat.coins(var11, "coins"), 0.0, 2.1474836E9F);
               break;
            }
         }
      }

      if (var7 == var5) {
         return null;
      } else {
         this.set(var7, var2);
         if (var5 < 1.5E10 && var7 >= 1.5E10) {
            return "You've reached the daily bazaar limit. It resets in " + untilReset(var2) + ".";
         } else {
            return var5 < 1.2E10 && var7 >= 1.2E10
               ? "You have about " + Coins.compact(1.5E10 - var7) + " of your daily bazaar limit left. It resets in " + untilReset(var2) + "."
               : null;
         }
      }
   }

   private static long day(long var0) {
      return Math.floorDiv(var0, 86400000L);
   }

   private void load() {
      if (Files.exists(this.file, new LinkOption[0])) {
         try {
            DailyLimit.Saved var1 = (DailyLimit.Saved)GSON.fromJson(Files.readString(this.file), DailyLimit.Saved.class);
            if (var1 != null) {
               this.saved = var1;
            }
         } catch (IOException | JsonParseException var2) {
            BazaarHelper.LOGGER.warn("Could not read the saved daily limit", var2);
         }
      }
   }

   private void save() {
      try {
         Files.createDirectories(this.file.getParent(), new FileAttribute[0]);
         Files.writeString(this.file, GSON.toJson(this.saved), new OpenOption[0]);
      } catch (IOException var2) {
         BazaarHelper.LOGGER.warn("Could not save the daily limit", var2);
      }
   }

   private static class Saved {
      long day;
      double used;
   }
}
