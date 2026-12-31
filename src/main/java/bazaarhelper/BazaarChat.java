package bazaarhelper;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class BazaarChat {
   private static final String AMOUNT = "(?<amount>[\\d,]+)x (?<item>.+?)";
   static final Pattern BOUGHT = message("Bought (?<amount>[\\d,]+)x (?<item>.+?) for (?<coins>\\S+) coins");
   static final Pattern SOLD = message("Sold (?<amount>[\\d,]+)x (?<item>.+?) for (?<coins>\\S+) coins");
   static final Pattern BUY_ORDER = message("Buy Order Setup! (?<amount>[\\d,]+)x (?<item>.+?) for (?<coins>\\S+) coins");
   static final Pattern SELL_OFFER = message("Sell Offer Setup! (?<amount>[\\d,]+)x (?<item>.+?) for (?<coins>\\S+) coins");
   static final Pattern ORDER_FLIPPED = message("Order Flipped! (?<amount>[\\d,]+)x (?<item>.+?) for (?<coins>\\S+) coins of total expected profit");
   static final Pattern BUY_CLAIMED = message("Claimed (?<amount>[\\d,]+)x (?<item>.+?) worth (?<coins>\\S+) coins bought for (?<each>[^\\s!]+) each");
   static final Pattern SELL_CLAIMED = message("Claimed (?<coins>\\S+) coins from selling (?<amount>[\\d,]+)x (?<item>.+?) at \\S+ each");
   static final Pattern BUY_FILLED = message("Your Buy Order for (?<amount>[\\d,]+)x (?<item>.+?) was filled");
   static final Pattern SELL_FILLED = message("Your Sell Offer for (?<amount>[\\d,]+)x (?<item>.+?) was filled");
   static final Pattern BUY_CANCELLED = message("Cancelled! Refunded (?<coins>\\S+) coins from cancelling Buy Order");
   static final Pattern SELL_CANCELLED = message("Cancelled! Refunded (?<amount>[\\d,]+)x (?<item>.+?) from cancelling Sell Offer");
   static final Pattern LIMIT_REACHED = message("You reached the daily limit (of coins you may create orders for|in items value that you may sell)");

   private BazaarChat() {
   }

   static String clean(String var0) {
      String var1 = var0.replaceAll("§.", "").trim();
      return var1.startsWith("[Bazaar] ") ? var1 : null;
   }

   static String item(Matcher var0) {
      return var0.group("item").trim();
   }

   static long amount(Matcher var0) {
      return Long.parseLong(var0.group("amount").replace(",", ""));
   }

   static double coins(Matcher var0, String var1) {
      return Coins.parse(var0.group(var1));
   }

   private static Pattern message(String var0) {
      return Pattern.compile("^\\[Bazaar] " + var0);
   }
}
