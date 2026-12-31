package bazaarhelper;

import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

public final class BazaarNearby {
   private static final Pattern NPC_NAME = Pattern.compile("(§.)*Bazaar( Agent)?(§.)*");
   private static final int NPC_CHECK_TICKS = 10;
   private static final int CLOSE_DELAY_TICKS = 10;
   private static final double EXTRA_HEIGHT = 3.0;
   private static boolean menuOpen;
   private static boolean nearNpc;
   private static int ticksWithoutScreen;
   private static int ticks;

   private BazaarNearby() {
   }

   public static boolean check() {
      return menuOpen || nearNpc;
   }

   public static boolean isMenuOpen() {
      return menuOpen;
   }

   public static void tick(Minecraft var0) {
      updateMenu(var0.gui.screen());
      if (++ticks % 10 == 0) {
         nearNpc = isNpcInRange(var0);
      }
   }

   public static void reset() {
      menuOpen = false;
      nearNpc = false;
   }

   private static void updateMenu(Screen var0) {
      if (var0 == null) {
         if (++ticksWithoutScreen >= 10) {
            menuOpen = false;
         }
      } else {
         ticksWithoutScreen = 0;
         if (var0 instanceof AbstractContainerScreen && var0.getTitle().getString().contains("Bazaar")) {
            menuOpen = true;
         }
      }
   }

   private static boolean isNpcInRange(Minecraft var0) {
      if (var0.level != null && var0.player != null) {
         double var1 = Config.get().npcRadius;

         for (Entity var4 : var0.level.entitiesForRendering()) {
            double var5 = var4.getX() - var0.player.getX();
            double var7 = var4.getY() - var0.player.getY();
            double var9 = var4.getZ() - var0.player.getZ();
            if (!(var5 * var5 + var9 * var9 > var1 * var1) && !(Math.abs(var7) > var1 + 3.0)) {
               Component var11 = var4.getCustomName();
               if (var11 != null && isNpcName(var11.getString())) {
                  return true;
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   static boolean isNpcName(String var0) {
      return NPC_NAME.matcher(var0.trim()).matches();
   }
}
