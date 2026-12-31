package bazaarhelper;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.NonNullList;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;

public final class MaxBuyButton {
   private static final String AMOUNT_TITLE = "How many do you want?";
   private static final String SIGN_NAME = "Custom Amount";
   private static final String BUY_ORDER_NAME = "Create Buy Order";
   private static final Pattern TOP_ORDER = Pattern.compile("^- (?<price>[\\d,.]+) coins each");
   private static final Pattern MOST_ALLOWED = Pattern.compile("Buy up to (?<amount>[\\d,]+)x");
   private static final Pattern PURSE = Pattern.compile("(?:Purse|Piggy): (?<coins>[\\d,.]+)");
   private static final long USUAL_MOST_ALLOWED = 71680L;
   private static final int SIZE = 18;
   private static final int MENU_WIDTH = 176;
   private static final int INFO_GAP = 5;
   private static final int LINE_HEIGHT = 10;
   private static final int GREEN = -13730510;
   private static final int BRIGHT_GREEN = -12345273;
   private static final int GRAY = -11184811;
   private static final int BACKGROUND = -1073741824;
   private static final int GOLD = -22016;
   private static final int WHITE = -1;
   private static double topOrder = -1.0;
   private static MaxBuyButton.Button button;
   private static boolean copied;
   private static int screenWidth;
   private static int screenHeight;

   private MaxBuyButton() {
   }

   public static void tick(Minecraft var0) {
      button = null;
      if (Config.get().showMaxBuy && var0.level != null && var0.gui.screen() instanceof AbstractContainerScreen var1) {
         NonNullList var10 = var1.getMenu().slots;
         if (!OrderMenuReader.clean(var1.getTitle()).equals("How many do you want?")) {
            copied = false;
            readTopOrder(var10);
         } else {
            int var3 = find(var10, "Custom Amount");
            if (var3 >= 0 && var3 + 1 < var10.size()) {
               String var4 = OrderMenuReader.find(MOST_ALLOWED, "amount", OrderMenuReader.lore(((Slot)var10.get(var3)).getItem()));
               long var5 = var4 == null ? 71680L : Long.parseLong(var4.replace(",", ""));
               double var7 = topOrder > 0.0 ? topOrder + 0.1 : -1.0;
               Slot var9 = (Slot)var10.get(var3 + 1);
               button = new MaxBuyButton.Button(var9.x, var9.y, var10.size(), var7, mostAffordable(purse(var0.level.getScoreboard()), var7, var5));
            }
         }
      }
   }

   public static void reset() {
      button = null;
      topOrder = -1.0;
   }

   static long mostAffordable(double var0, double var2, long var4) {
      return !(var0 < 0.0) && !(var2 <= 0.0) ? Math.min(var4, (long)Math.floor(var0 / var2)) : -1L;
   }

   static double readPurse(String var0) {
      Matcher var1 = PURSE.matcher(var0.replaceAll("§.", ""));
      return var1.find() ? Coins.parse(var1.group("coins")) : -1.0;
   }

   static double readTopOrder(String var0) {
      Matcher var1 = TOP_ORDER.matcher(var0);
      return var1.find() ? Coins.parse(var1.group("price")) : -1.0;
   }

   public static void draw(GuiGraphicsExtractor var0, int var1, int var2) {
      MaxBuyButton.Button var3 = button;
      if (var3 != null && Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen) {
         Font var4 = Minecraft.getInstance().font;
         int var5 = var3.left(var0.guiWidth());
         int var6 = var3.top(var0.guiHeight());
         boolean var7 = var3.amount > 0L;
         boolean var8 = var3.contains(var1, var2, var0.guiWidth(), var0.guiHeight());
         var0.fill(var5, var6, var5 + 18, var6 + 18, !var7 ? -11184811 : (var8 ? -12345273 : -13730510));
         String var9 = "MAX";
         var0.text(var4, var9, var5 + (19 - var4.width(var9)) / 2, var6 + (18 - 9) / 2 + 1, -1, true);
         List<String> var10 = info(var3);
         int var11 = 0;

         for (String var13 : var10) {
            var11 = Math.max(var11, var4.width(var13));
         }

         int var14 = (var0.guiWidth() + 176) / 2 + 5;
         var0.fill(var14, var6 - 3, var14 + var11 + 6, var6 + var10.size() * 10 + 2, -1073741824);

         for (int var15 = 0; var15 < var10.size(); var15++) {
            var0.text(var4, (String)var10.get(var15), var14 + 3, var6 + var15 * 10, var15 == 0 ? -22016 : -1, true);
         }
      }
   }

   private static List<String> info(MaxBuyButton.Button var0) {
      if (var0.price <= 0.0) {
         return List.of("Max: unknown", "No top order to go by");
      }

      String var1 = "at " + Coins.full(var0.price) + " each";
      if (var0.amount < 0L) {
         return List.of("Max: unknown", "Can't see your purse");
      }

      if (var0.amount == 0L) {
         return List.of("Max: 0", var1);
      }

      String var2 = String.format(Locale.US, "Max: %,d", new Object[]{var0.amount});
      return copied ? List.of(var2, var1, "Copied! Click the sign,", "press Ctrl+V, then Done") : List.of(var2, var1, "Click MAX to copy");
   }

   public static boolean click(double var0, double var2) {
      Minecraft var4 = Minecraft.getInstance();
      MaxBuyButton.Button var5 = button;
      if (var5 == null || var4.player == null || !(var4.gui.screen() instanceof AbstractContainerScreen)) {
         return false;
      }

      if (!var5.contains(var0, var2, screenWidth, screenHeight)) {
         return false;
      }

      if (var5.amount > 0L) {
         var4.keyboardHandler.setClipboard(Long.toString(var5.amount));
         copied = true;
         var4.player.playSound(SoundEvents.ARROW_HIT_PLAYER, 0.5F, 1.5F);
      }

      return true;
   }

   public static void onScreenSize(int var0, int var1) {
      screenWidth = var0;
      screenHeight = var1;
   }

   private static void readTopOrder(List<Slot> var0) {
      int var1 = find(var0, "Create Buy Order");
      if (var1 >= 0) {
         topOrder = -1.0;

         for (String var3 : OrderMenuReader.lore(((Slot)var0.get(var1)).getItem())) {
            double var4 = readTopOrder(var3);
            if (!(var4 <= 0.0)) {
               topOrder = var4;
               return;
            }
         }
      }
   }

   private static int find(List<Slot> var0, String var1) {
      for (int var2 = 0; var2 < var0.size(); var2++) {
         if (!((Slot)var0.get(var2)).getItem().isEmpty() && OrderMenuReader.clean(((Slot)var0.get(var2)).getItem().getHoverName()).equals(var1)) {
            return var2;
         }
      }

      return -1;
   }

   private static double purse(Scoreboard var0) {
      for (ScoreHolder var2 : var0.getTrackedPlayers()) {
         PlayerTeam var3 = var0.getPlayersTeam(var2.getScoreboardName());
         if (var3 != null) {
            double var4 = readPurse(var3.getPlayerPrefix().getString() + var3.getPlayerSuffix().getString());
            if (var4 >= 0.0) {
               return var4;
            }
         }
      }

      return -1.0;
   }

   record Button(int x, int y, int slots, double price, long amount) {
      int left(int var1) {
         return (var1 - 176) / 2 + this.x - 1;
      }

      int top(int var1) {
         return LimitText.menuTop(var1, this.slots) + this.y - 1;
      }

      boolean contains(double var1, double var3, int var5, int var6) {
         int var7 = this.left(var5);
         int var8 = this.top(var6);
         return var1 >= var7 && var1 < var7 + 18 && var3 >= var8 && var3 < var8 + 18;
      }
   }
}
