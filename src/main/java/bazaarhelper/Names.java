package bazaarhelper;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Names {
   private static final Pattern ESSENCE = Pattern.compile("(?:^|\\s)([A-Za-z]+) Essence");
   private static final Pattern SHARD = Pattern.compile("^(.+?) Shard\\b");
   private static final Pattern ENCHANT = Pattern.compile("^(.+?) ([IVX]+|\\d+)$");
   private static final Map<Character, Integer> ROMAN = Map.of('I', 1, 'V', 5, 'X', 10);

   private Names() {
   }

   public static String fromId(String var0) {
      if (var0.startsWith("ENCHANTMENT_")) {
         return titleCase(var0.substring("ENCHANTMENT_".length()));
      } else if (var0.startsWith("ESSENCE_")) {
         return titleCase(var0.substring("ESSENCE_".length())) + " Essence";
      } else {
         return var0.startsWith("SHARD_") ? titleCase(var0.substring("SHARD_".length())) + " Shard" : titleCase(var0);
      }
   }

   public static List<String> guessIds(String var0) {
      String var1 = var0.replaceFirst("^(BUY|SELL) ", "").trim();
      Matcher var2 = ESSENCE.matcher(var1);
      if (var2.find()) {
         return List.of("ESSENCE_" + toId(var2.group(1)));
      } else {
         Matcher var3 = SHARD.matcher(var1);
         if (var3.find()) {
            return List.of("SHARD_" + toId(var3.group(1)));
         } else {
            Matcher var4 = ENCHANT.matcher(var1);
            if (var4.find()) {
               String var5 = toId(var4.group(1)) + "_" + level(var4.group(2));
               return List.of("ENCHANTMENT_" + var5, "ENCHANTMENT_ULTIMATE_" + var5);
            } else {
               return List.of();
            }
         }
      }
   }

   private static String toId(String var0) {
      return var0.toUpperCase(Locale.ROOT).replace("'", "").replace('-', '_').replace(' ', '_');
   }

   private static int level(String var0) {
      if (Character.isDigit(var0.charAt(0))) {
         return Integer.parseInt(var0);
      }

      byte var1 = 0;

      for (int var2 = 0; var2 < var0.length(); var2++) {
         int var3 = (Integer)ROMAN.get(var0.charAt(var2));
         boolean var4 = var2 + 1 < var0.length() && (Integer)ROMAN.get(var0.charAt(var2 + 1)) > var3;
         var1 += var4 ? -var3 : var3;
      }

      return var1;
   }

   private static String titleCase(String var0) {
      StringBuilder var1 = new StringBuilder();

      for (String var5 : var0.split("[_:]")) {
         if (!var5.isEmpty()) {
            if (!var1.isEmpty()) {
               var1.append(' ');
            }

            var1.append(var5.charAt(0)).append(var5.substring(1).toLowerCase(Locale.ROOT));
         }
      }

      return var1.toString();
   }
}
