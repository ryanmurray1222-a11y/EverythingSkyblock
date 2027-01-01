package dev.everythingsb.mixin;

import dev.everythingsb.features.inventory.SlotLock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the drop key from dropping a locked hotbar slot. */
@Mixin(targets = "net.minecraft.client.multiplayer.MultiPlayerGameMode")
public abstract class DropMixin {
    @Inject(method = "dropItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void everythingsb$drop(CallbackInfo info) {
        if (SlotLock.blocksDrop()) info.cancel();
    }
}
