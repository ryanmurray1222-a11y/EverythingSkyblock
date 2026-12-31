package bazaarhelper;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public final class OrderOverlay {
   private static final int SLOT = 16;
   private static final int MENU_WIDTH = 176;
   private static Screen screen;
   private static List<OrderOverlay.Mark> marks = List.of();
   private static int slotCount;

   private OrderOverlay() {
   }

   public static void set(Screen var0, int var1, List<OrderOverlay.Mark> var2) {
      screen = var0;
      slotCount = var1;
      marks = List.copyOf(var2);
   }

   public static void clear() {
      screen = null;
      marks = List.of();
   }

   public static void draw(Screen var0, GuiGraphicsExtractor var1) {
      if (var0 == screen && isShown()) {
         int var2 = (var1.guiWidth() - 176) / 2;
         int var3 = LimitText.menuTop(var1.guiHeight(), slotCount);

         for (OrderOverlay.Mark var5 : marks) {
            int var6 = var2 + var5.x;
            int var7 = var3 + var5.y;
            var1.fill(var6, var7, var6 + 16, var7 + 16, overlayColor(var5.state));
         }
      }
   }

   public static void addToTooltip(ItemStack var0, List<Component> var1) {
      if (!var1.isEmpty() && isShown() && Minecraft.getInstance().gui.screen() == screen) {
         OrderTracker.State var2 = stateFor(marks, OrderMenuReader.describe(var0));
         if (var2 != null) {
            var1.set(
               0,
               Component.empty()
                  .append((Component)var1.getFirst())
                  .append(Component.literal(" - ").withStyle(ChatFormatting.GRAY))
                  .append(Component.literal(label(var2)).withStyle(textColor(var2)))
            );
         }
      }
   }

   static OrderTracker.State stateFor(List<OrderOverlay.Mark> var0, String var1) {
      for (OrderOverlay.Mark var3 : var0) {
         if (var3.description.equals(var1)) {
            return var3.state;
         }
      }

      return null;
   }

   private static boolean isShown() {
      return !marks.isEmpty() && Config.get().showOrderOverlay && BazaarHelper.isOnSkyBlock();
   }

   private static String label(OrderTracker.State var0) {
      return switch (var0) {
         case BEST -> "Competitive";
         case MATCHED -> "Matched";
         case OUTDATED -> "Outdated";
      };
   }

   private static ChatFormatting textColor(OrderTracker.State var0) {
      return switch (var0) {
         case BEST -> ChatFormatting.GREEN;
         case MATCHED -> ChatFormatting.YELLOW;
         case OUTDATED -> ChatFormatting.RED;
      };
   }

   private static int overlayColor(OrderTracker.State var0) {
      return switch (var0) {
         case BEST -> -2145333184;
         case MATCHED -> -2130718688;
         case OUTDATED -> -2130763744;
      };
   }

   public record Mark(int x, int y, String description, OrderTracker.State state) {
   }
}
