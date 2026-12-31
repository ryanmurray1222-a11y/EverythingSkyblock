package bazaarhelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

public final class LimitText {
   private static final int GOLD = -22016;
   private static final int LINE_HEIGHT = 10;
   private static final int LINES = 2;
   private static final int MENU_BASE_HEIGHT = 114;
   private static final int ROW_HEIGHT = 18;
   private static final int SLOTS_PER_ROW = 9;
   private static final int INVENTORY_SLOTS = 36;

   private LimitText() {
   }

   public static void draw(GuiGraphicsExtractor var0) {
      if (Config.get().showLimit && BazaarHelper.isOnSkyBlock() && BazaarNearby.isMenuOpen()) {
         Minecraft var1 = Minecraft.getInstance();
         if (var1.gui.screen() instanceof AbstractContainerScreen var2) {
            long var6 = System.currentTimeMillis();
            int var5 = top(var0.guiHeight(), var2.getMenu().slots.size());
            drawCentered(var0, var1.font, "Daily limit: " + Coins.compact(BazaarHelper.limit().used(var6)) + " / " + Coins.compact(1.5E10), var5);
            drawCentered(var0, var1.font, "Resets in " + DailyLimit.untilReset(var6), var5 + 10);
         }
      }
   }

   static int height() {
      return 20 + Config.get().limitGap;
   }

   static int top(int var0, int var1) {
      return Math.max(1, menuTop(var0, var1) - height());
   }

   static int menuTop(int var0, int var1) {
      int var2 = (var1 - 36) / 9;
      return (var0 - 114 - var2 * 18) / 2;
   }

   private static void drawCentered(GuiGraphicsExtractor var0, Font var1, String var2, int var3) {
      var0.text(var1, var2, (var0.guiWidth() - var1.width(var2)) / 2, var3, -22016, true);
   }
}
