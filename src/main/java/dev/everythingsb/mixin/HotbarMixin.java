package dev.everythingsb.mixin;

import dev.everythingsb.features.visual.Rarity;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Rarity colours behind hotbar items. Optional. */
@Mixin(Hud.class)
public class HotbarMixin {
    @Inject(method = "extractSlot", at = @At("HEAD"), require = 0)
    private void everythingsb$rarity(GuiGraphicsExtractor g, int x, int y, DeltaTracker delta, Player player, ItemStack stack, int seed, CallbackInfo info) {
        Rarity.draw(g, stack, x, y);
    }
}
