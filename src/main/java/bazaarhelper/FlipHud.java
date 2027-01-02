package bazaarhelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import skysuite.SuiteScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

public final class FlipHud {
   private static final int WHITE = -1;
   private static final int YELLOW = -171;
   private static final int GREEN = -11141291;
   private static final int AQUA = -11141121;
   private static final int RED = -43691;
   private static final int GRAY = -5592406;
   private static final int ORANGE = -22016;
   private static final int BACKGROUND = -1879048192;
   private static final int COLUMNS = 5;
   private static final int PADDING = 3;
   private static final int COLUMN_GAP = 8;
   private static final int TABLE_GAP = 3;
   private static final int MENU_WIDTH = 176;
   private static final int MENU_HEIGHT = 222;
   private static final float SMALLEST_SCALE = 0.5F;

   private FlipHud() {
   }

   public static void drawInGame(GuiGraphicsExtractor var0, DeltaTracker var1) {
      if (Minecraft.getInstance().gui.screen() == null) {
         draw(var0, false);
      }
   }

   public static void drawOnMenu(GuiGraphicsExtractor var0) {
      if (!(Minecraft.getInstance().gui.screen() instanceof SuiteScreen) && !dev.everythingsb.features.ah.SearchModule.searching(Minecraft.getInstance().gui.screen())) {
         draw(var0, Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen);
      }
   }

   private static void draw(GuiGraphicsExtractor var0, boolean var1) {
      Config var2 = Config.get();
      if (var2.showFlips && BazaarHelper.isOnSkyBlock()) {
         if (var2.showFlipsEverywhere || BazaarNearby.check()) {
            List<List<FlipHud.Cell[]>> var3 = new ArrayList<>();
            var3.add(table("Bazaar flips", BazaarData.flips(), var2.flipRows));
            if (var2.showCrafts) {
               var3.add(table("Craft flips", BazaarData.crafts().stream().map(CraftFlip::flip).toList(), var2.flipRows));
            }

            if (var2.showNpc) {
               var3.add(table("NPC flips", NpcFlips.find(var2), var2.flipRows));
            }

            var3.add(totals());
            Font var4 = Minecraft.getInstance().font;
            int[] var5 = new int[5];
            int var6 = 0;

            for (List<FlipHud.Cell[]> var8 : var3) {
               for (FlipHud.Cell[] var10 : var8) {
                  if (var10.length == 1) {
                     var6 = Math.max(var6, var4.width(var10[0].text));
                  } else {
                     for (int var11 = 0; var11 < var10.length; var11++) {
                        var5[var11] = Math.max(var5[var11], var4.width(var10[var11].text));
                     }
                  }
               }
            }

            int var20 = 38;

            for (int var29 : var5) {
               var20 += var29;
            }

            var20 = Math.max(var20, var6 + 6);
            int var23 = 9 + 1;
            int var25 = -3;

            for (List<FlipHud.Cell[]> var30 : var3) {
               var25 += var30.size() * var23 + 6 + 3;
            }

            float var28 = var1 ? scaleBesideMenu(var2.hudX, var2.hudY, var20, var25, var0.guiWidth(), var0.guiHeight()) : 1.0F;
            var0.pose().pushMatrix();
            var0.pose().translate(var2.hudX, var2.hudY);
            var0.pose().scale(var28);
            int var31 = 0;

            for (List<FlipHud.Cell[]> var13 : var3) {
               int var14 = var13.size() * var23 + 6;
               var0.fill(0, var31, var20, var31 + var14, -1879048192);
               int var15 = var31 + 3;

               for (FlipHud.Cell[] var17 : var13) {
                  int var18 = 3;

                  for (int var19 = 0; var19 < var17.length; var19++) {
                     var0.text(var4, var17[var19].text, var18, var15, var17[var19].color, true);
                     var18 += var5[var19] + 8;
                  }

                  var15 += var23;
               }

               var31 += var14 + 3;
            }

            var0.pose().popMatrix();
         }
      }
   }

   static float scaleBesideMenu(int var0, int var1, int var2, int var3, int var4, int var5) {
      int var6 = (var4 - 176) / 2;
      int var7 = (var5 - 222) / 2 - LimitText.height();
      boolean var8 = var0 < var6 && var0 + var2 > var6 && var1 + var3 > var7 && var1 < var7 + LimitText.height() + 222;
      return !var8 ? 1.0F : Math.clamp((float)(var6 - 3 - var0) / var2, 0.5F, 1.0F);
   }

   private static List<FlipHud.Cell[]> table(String var0, List<Flip> var1, int var2) {
      ArrayList var3 = new ArrayList();
      var3.add(
         new FlipHud.Cell[]{
            new FlipHud.Cell(var0, -22016),
            new FlipHud.Cell("Profit each", -22016),
            new FlipHud.Cell("Margin", -22016),
            new FlipHud.Cell("Max/hour", -22016),
            new FlipHud.Cell("Trend", -22016)
         }
      );

      for (Flip var5 : var1.subList(0, Math.min(var2, var1.size()))) {
         var3.add(
            new FlipHud.Cell[]{
               new FlipHud.Cell(BazaarData.displayName(var5.id()), -1),
               new FlipHud.Cell(Coins.compact(var5.profitEach()), -171),
               new FlipHud.Cell(String.format(Locale.US, "%.1f%%", new Object[]{var5.margin()}), -11141291),
               new FlipHud.Cell(Coins.compact(var5.coinsPerHour()), -11141121),
               trend(var5.id())
            }
         );
      }

      if (var1.isEmpty()) {
         var3.add(new FlipHud.Cell[]{new FlipHud.Cell(BazaarData.isFresh() ? "None match your settings" : "Waiting for prices...", -5592406)});
      }

      return var3;
   }

   private static FlipHud.Cell trend(String var0) {
      Double var1 = BazaarData.trends().change(var0);
      if (var1 == null) {
         return new FlipHud.Cell("...", -5592406);
      } else {
         return Math.abs(var1) < 0.5
            ? new FlipHud.Cell("steady", -5592406)
            : new FlipHud.Cell(String.format(Locale.US, "%+.1f%%", new Object[]{var1}), var1 > 0.0 ? -11141291 : -43691);
      }
   }

   private static List<FlipHud.Cell[]> totals() {
      double var0 = BazaarHelper.profits().profit();
      double hour = BazaarHelper.profits().perHour();
      String var2 = "Session: " + Coins.signed(var0) + (hour == 0.0 ? "" : ", " + "about " + Coins.signed(hour) + "/hour");
      ArrayList var3 = new ArrayList();
      var3.add(new FlipHud.Cell[]{new FlipHud.Cell(var2, var0 < 0.0 ? -43691 : -11141291)});
      return var3;
   }

   private record Cell(String text, int color) {
   }
}
