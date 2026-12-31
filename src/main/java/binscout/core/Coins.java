package binscout.core;

import java.util.Locale;

public final class Coins {
   private Coins() {
   }

   public static String format(double coins) {
      double size = Math.abs(coins);
      if (size >= 9.99995E8) {
         return String.format(Locale.ROOT, "%.2fb", new Object[]{coins / 1.0E9});
      } else if (size >= 999950.0) {
         return String.format(Locale.ROOT, "%.2fm", new Object[]{coins / 1000000.0});
      } else {
         return size >= 1000.0
            ? String.format(Locale.ROOT, "%.1fk", new Object[]{coins / 1000.0})
            : String.format(Locale.ROOT, coins == Math.rint(coins) ? "%.0f" : "%.1f", new Object[]{coins});
      }
   }

   public static double parse(String text) {
      String value = text.trim().toLowerCase(Locale.ROOT);
      double scale = value.endsWith("b") ? 1.0E9 : (value.endsWith("m") ? 1000000.0 : (value.endsWith("k") ? 1000.0 : 1.0));
      if (scale != 1.0) {
         value = value.substring(0, value.length() - 1);
      }

      if (!value.matches("\\d+(\\.\\d+)?")) {
         throw new NumberFormatException(text);
      } else {
         return Double.parseDouble(value) * scale;
      }
   }
}
