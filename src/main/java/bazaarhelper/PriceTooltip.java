package bazaarhelper;

import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

public final class PriceTooltip {
   private PriceTooltip() {
   }

   public static void add(ItemStack var0, List<Component> var1) {
      if (Config.get().showTooltips && BazaarHelper.isOnSkyBlock() && !var0.isEmpty()) {
         BazaarProduct var2 = findProduct(var0);
         if (var2 != null) {
            var1.add(Component.empty());
            var1.add(priceLine("Bazaar Buy: ", var2.instantBuy(), var0.getCount()));
            var1.add(priceLine("Bazaar Sell: ", var2.instantSell(), var0.getCount()));
            Double var3 = BazaarData.trends().change(var2.id());
            if (var3 != null) {
               ChatFormatting var4 = Math.abs(var3) < 0.5 ? ChatFormatting.GRAY : (var3 > 0.0 ? ChatFormatting.GREEN : ChatFormatting.RED);
               var1.add(
                  Component.literal("Bazaar Trend: ")
                     .withStyle(ChatFormatting.GOLD)
                     .append(Component.literal(String.format(Locale.US, "%+.1f%% in %d min", new Object[]{var3, 30})).withStyle(var4))
               );
            }
         }
      }
   }

   /** What any NPC pays for it. Own switch, because it also helps for things that aren't on the bazaar. */
   public static void addNpc(ItemStack stack, List<Component> lines) {
      if (!dev.everythingsb.util.Config.INSTANCE.npcPrices || !BazaarHelper.isOnSkyBlock() || stack.isEmpty()) {
         return;
      }

      BazaarProduct product = findProduct(stack);
      String id = product != null ? product.id() : dev.everythingsb.util.Stacks.id(stack);
      double price = id.isEmpty() ? 0.0 : dev.everythingsb.util.Market.npcPrice(id);
      if (price > 0.0) {
         lines.add(priceLine("NPC Sell: ", price, stack.getCount()));
      }
   }

   private static Component priceLine(String var0, double var1, int var3) {
      MutableComponent var4;
      if (var1 <= 0.0) {
         var4 = Component.literal("no orders").withStyle(ChatFormatting.RED);
      } else {
         String var5 = Coins.full(var1 * var3) + " coins";
         if (var3 > 1) {
            var5 = var5 + " (" + Coins.full(var1) + " each)";
         }

         var4 = Component.literal(var5).withStyle(ChatFormatting.YELLOW);
      }

      return Component.literal(var0).withStyle(ChatFormatting.GOLD).append(var4);
   }

   static BazaarProduct findProduct(ItemStack var0) {
      CompoundTag var1 = ((CustomData)var0.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)).copyTag();
      String var2 = var1.getStringOr("id", "");
      if (var2.equals("ENCHANTED_BOOK")) {
         CompoundTag var6 = var1.getCompoundOrEmpty("enchantments");
         if (var6.keySet().size() != 1) {
            return null;
         }

         String var7 = (String)var6.keySet().iterator().next();
         return BazaarData.product("ENCHANTMENT_" + var7.toUpperCase(Locale.ROOT) + "_" + var6.getIntOr(var7, 0));
      } else {
         if (!var2.isEmpty() && !var2.equals("ATTRIBUTE_SHARD")) {
            return BazaarData.product(var2);
         }

         for (String var4 : Names.guessIds(var0.getHoverName().getString())) {
            BazaarProduct var5 = BazaarData.product(var4);
            if (var5 != null) {
               return var5;
            }
         }

         return null;
      }
   }
}
