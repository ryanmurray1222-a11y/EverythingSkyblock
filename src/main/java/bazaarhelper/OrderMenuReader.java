package bazaarhelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

public final class OrderMenuReader {
   private static final int ORDERS_CHECK_TICKS = 5;
   private static final Pattern ORDERS_TITLE = Pattern.compile("(Your|Co-op) Bazaar Orders");
   private static final Pattern CONFIRM_TITLE = Pattern.compile("Confirm (Buy Order|Sell Offer)");
   private static final Pattern NAME = Pattern.compile("(?<side>BUY|SELL) (?<item>.+)");
   private static final Pattern AMOUNT = Pattern.compile("(?:Order|Offer) amount: (?<amount>[\\d,]+)x");
   private static final Pattern PRICE = Pattern.compile("Price per unit: (?<price>[\\d,.]+) coins");
   private static final Pattern OWNER = Pattern.compile("By: (?:\\[[^]]+] )?(?<name>\\S+)");
   private static int ticks;

   private OrderMenuReader() {
   }

   public static boolean tick(Minecraft var0, OrderTracker var1) {
      ticks++;
      if (var0.player != null && var0.gui.screen() instanceof AbstractContainerScreen var2) {
         String var8 = clean(var2.getTitle());
         NonNullList var4 = var2.getMenu().slots;
         if (CONFIRM_TITLE.matcher(var8).matches()) {
            readConfirmPrice(var4, var1);
            return false;
         } else if (ticks % 5 != 0 || !ORDERS_TITLE.matcher(var8).matches()) {
            return false;
         } else if (!var4.isEmpty() && !((Slot)var4.getFirst()).getItem().isEmpty()) {
            List<OrderMenuReader.Shown> var5 = readOrders(var4);
            String var6 = clean(var0.player.getName());
            boolean var7 = var1.onOrdersMenu(
               var5.stream().filter(var1x -> var1x.owner == null || var1x.owner.equals(var6)).map(OrderMenuReader.Shown::order).toList()
            );
            OrderOverlay.set(var2, var4.size(), marks(var5));
            return var7;
         } else {
            return false;
         }
      } else {
         OrderOverlay.clear();
         return false;
      }
   }

   private static List<OrderOverlay.Mark> marks(List<OrderMenuReader.Shown> var0) {
      ArrayList var1 = new ArrayList();

      for (OrderMenuReader.Shown var3 : var0) {
         OrderTracker.Order var4 = var3.order;
         BazaarProduct var5 = BazaarData.product(var4.id);
         if (var5 != null && var4.isOpen()) {
            List<OrderTracker.Order> var6 = var0.stream().filter(var1x -> Objects.equals(var1x.owner, var3.owner)).map(OrderMenuReader.Shown::order).toList();
            var1.add(
               new OrderOverlay.Mark(var3.slot.x, var3.slot.y, describe(var3.slot.getItem()), OrderTracker.stateOf(var4, var5, BazaarData.pricesFrom(), var6))
            );
         }
      }

      return var1;
   }

   private static void readConfirmPrice(List<Slot> var0, OrderTracker var1) {
      for (Slot var3 : var0) {
         String var4 = find(PRICE, "price", lore(var3.getItem()));
         if (var4 != null) {
            var1.onConfirmScreen(Coins.parse(var4));
            return;
         }
      }
   }

   private static List<OrderMenuReader.Shown> readOrders(List<Slot> var0) {
      ArrayList var1 = new ArrayList();

      for (Slot var3 : var0) {
         ItemStack var4 = var3.getItem();
         if (!var4.isEmpty()) {
            Matcher var5 = NAME.matcher(clean(var4.getHoverName()));
            if (var5.matches()) {
               List<String> var6 = lore(var4);
               String var7 = find(AMOUNT, "amount", var6);
               String var8 = find(PRICE, "price", var6);
               String var9 = find(OWNER, "name", var6);
               if (var7 != null && var8 != null) {
                  String var10 = var5.group("item").trim();
                  BazaarProduct var11 = PriceTooltip.findProduct(var4);
                  String var12 = var11 != null ? var11.id() : BazaarData.idForName(var10);
                  if (var12 != null) {
                     boolean var13 = var6.stream().anyMatch(var0x -> var0x.equals("Expired!") || var0x.startsWith("Filled:") && var0x.contains("100%!"));
                     var1.add(
                        new OrderMenuReader.Shown(
                           var3,
                           var9,
                           new OrderTracker.Order(
                              var5.group("side").equals("BUY"), var10, var12, Coins.parse(var8), 0.0, Long.parseLong(var7.replace(",", "")), var13, 0L
                           )
                        )
                     );
                  }
               }
            }
         }
      }

      return var1;
   }

   static String describe(ItemStack var0) {
      return clean(var0.getHoverName()) + lore(var0);
   }

   static List<String> lore(ItemStack var0) {
      ItemLore var1 = (ItemLore)var0.getOrDefault(DataComponents.LORE, ItemLore.EMPTY);
      return var1.lines().stream().map(OrderMenuReader::clean).toList();
   }

   static String find(Pattern var0, String var1, List<String> var2) {
      for (String var4 : var2) {
         Matcher var5 = var0.matcher(var4);
         if (var5.find()) {
            return var5.group(var1);
         }
      }

      return null;
   }

   static String clean(Component var0) {
      return var0.getString().replaceAll("§.", "").trim();
   }

   private record Shown(Slot slot, String owner, OrderTracker.Order order) {
   }
}
