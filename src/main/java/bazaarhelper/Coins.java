package bazaarhelper;

import java.util.Locale;

public final class Coins {
   private Coins() {
   }

   public static String full(double var0) {
      return String.format(Locale.US, "%,.1f", new Object[]{var0});
   }

   public static String compact(double var0) {
      if (var0 >= 9.9995E8) {
         return String.format(Locale.US, "%.1fB", new Object[]{var0 / 1.0E9});
      } else if (var0 >= 999950.0) {
         return String.format(Locale.US, "%.1fM", new Object[]{var0 / 1000000.0});
      } else {
         return var0 >= 1000.0 ? String.format(Locale.US, "%.1fk", new Object[]{var0 / 1000.0}) : String.format(Locale.US, "%.1f", new Object[]{var0});
      }
   }

   public static String signed(double var0) {
      return (var0 < 0.0 ? "-" : "+") + compact(Math.abs(var0));
   }

   public static double parse(String var0) {
      String var1 = var0.trim().toLowerCase(Locale.ROOT).replace(",", "");
      if (!var1.matches("\\d+(\\.\\d+)?[kmb]?")) {
         return -1.0;
      }

      double var2 = switch (var1.charAt(var1.length() - 1)) {
         case 'b' -> 1.0E9;
         case 'k' -> 1000.0;
         case 'm' -> 1000000.0;
         default -> 1.0;
      };
      if (var2 > 1.0) {
         var1 = var1.substring(0, var1.length() - 1);
      }

      return Double.parseDouble(var1) * var2;
   }
}
