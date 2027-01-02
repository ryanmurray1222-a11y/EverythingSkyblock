package bazaarhelper;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.AllowGame;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AfterExtract;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AfterForeground;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AfterInit;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.AllowMouseClick;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class BazaarHelper implements ClientModInitializer {
   public static final Logger LOGGER = LoggerFactory.getLogger("bazaarhelper");
   private static final int TICKS_PER_SECOND = 20;
   private static final float LOW_PITCH = 0.6F;
   private static final float NORMAL_PITCH = 1.0F;
   private static final float HIGH_PITCH = 1.5F;
   private static ProfitTracker profits;
   private static OrderTracker orders;
   private static DailyLimit limit;
   private static String limitWarning;
   private static final List<OrderTracker.Order> FILLED_ORDERS = new ArrayList();
   private static boolean onSkyBlock;
   private static int ticks;

   public void onInitializeClient() {
      Config.load();
      profits = new ProfitTracker(Config.folder().resolve("bazaarhelper-trades.json"), Recipe.all(), BazaarData::displayName, BazaarHelper::marketPrice);
      orders = new OrderTracker(Config.folder().resolve("bazaarhelper-orders.json"), BazaarData::idForName);
      limit = new DailyLimit(Config.folder().resolve("bazaarhelper-limit.json"));
      ClientTickEvents.END_CLIENT_TICK.register(BazaarHelper::tick);
      ItemTooltipCallback.EVENT.register((ItemTooltipCallback)(var0, var1, var2, var3) -> {
         OrderOverlay.addToTooltip(var0, var3);
         PriceTooltip.add(var0, var3);
         PriceTooltip.addNpc(var0, var3);
      });
      HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath("bazaarhelper", "flips"), FlipHud::drawInGame);
      ScreenEvents.AFTER_INIT.register((AfterInit)(var0, var1, var2, var3) -> {
         MaxBuyButton.onScreenSize(var2, var3);
         ScreenMouseEvents.allowMouseClick(var1).register((AllowMouseClick)(var0x, var1x) -> !MaxBuyButton.click(var1x.x(), var1x.y()));
         ScreenEvents.afterForeground(var1).register((AfterForeground)(var0x, var1x, var2x, var3x, var4) -> OrderOverlay.draw(var0x, var1x));
         ScreenEvents.afterExtract(var1).register((AfterExtract)(var0x, var1x, var2x, var3x, var4) -> {
            FlipHud.drawOnMenu(var1x);
            LimitText.draw(var1x);
            MaxBuyButton.draw(var1x, var2x, var3x);
         });
      });
      ClientReceiveMessageEvents.ALLOW_GAME.register((AllowGame)(var0, var1) -> {
         if (!var1 && onSkyBlock) {
            readChat(var0.getString());
         }

         return true;
      });
   }

   public static boolean isOnSkyBlock() {
      return onSkyBlock;
   }

   private static double marketPrice(String var0) {
      BazaarProduct var1 = BazaarData.product(var0);
      return var1 != null && !(var1.instantBuy() <= 0.0) ? var1.instantBuy() : -1.0;
   }

   public static ProfitTracker profits() {
      return profits;
   }

   public static OrderTracker orders() {
      return orders;
   }

   public static DailyLimit limit() {
      return limit;
   }

   private static void tick(Minecraft var0) {
      if (++ticks % 20 == 0) {
         onSkyBlock = SkyBlock.isHere(var0);
         if (onSkyBlock) {
            BazaarData.refreshIfDue(orders.hasOpenOrders());
         }
      }

      if (onSkyBlock) {
         BazaarNearby.tick(var0);
         MaxBuyButton.tick(var0);
         boolean var1 = OrderMenuReader.tick(var0, orders);
         announce(var0, BazaarData.takeAlert());
         if (BazaarData.takeNewPrices() || var1) {
            checkOrders(var0);
         }

         announceFilled(var0);
         announceLimit(var0);
      } else {
         BazaarNearby.reset();
         MaxBuyButton.reset();
      }
   }

   private static void announce(Minecraft var0, FlipAlerts.Alert var1) {
      if (var1 != null && var0.player != null) {
         tell(var0, FlipCommand.alertMessage(var1));
         var0.player.playSound(SoundEvents.ARROW_HIT_PLAYER, 1.0F, 1.0F);
      }
   }

   private static void readChat(String var0) {
      profits.onChat(var0);
      String var1 = limit.onChat(var0, System.currentTimeMillis());
      if (var1 != null && Config.get().showLimit) {
         limitWarning = var1;
      }

      OrderTracker.Order var2 = orders.onChat(var0, Config.get().taxPercent, System.currentTimeMillis());
      if (var2 != null && Config.get().orderAlerts) {
         FILLED_ORDERS.add(var2);
      }
   }

   private static void checkOrders(Minecraft var0) {
      List<OrderTracker.Order> var1 = orders.check(BazaarData::product, BazaarData.pricesFrom());
      if (!var1.isEmpty() && Config.get().orderAlerts && var0.player != null) {
         for (OrderTracker.Order var3 : var1) {
            tell(var0, FlipCommand.orderMessage(var3));
         }

         var0.player.playSound(SoundEvents.ARROW_HIT_PLAYER, 1.0F, 0.6F);
      }
   }

   private static void announceFilled(Minecraft var0) {
      if (!FILLED_ORDERS.isEmpty() && var0.player != null) {
         for (OrderTracker.Order var2 : FILLED_ORDERS) {
            tell(var0, FlipCommand.filledMessage(var2));
         }

         FILLED_ORDERS.clear();
         var0.player.playSound(SoundEvents.ARROW_HIT_PLAYER, 1.0F, 1.5F);
      }
   }

   private static void announceLimit(Minecraft var0) {
      if (limitWarning != null && var0.player != null) {
         tell(var0, Component.literal(limitWarning).withStyle(ChatFormatting.RED));
         limitWarning = null;
         var0.player.playSound(SoundEvents.ARROW_HIT_PLAYER, 1.0F, 0.6F);
      }
   }

   private static void tell(Minecraft var0, Component var1) {
      var0.player.sendSystemMessage(var1);
   }
}
