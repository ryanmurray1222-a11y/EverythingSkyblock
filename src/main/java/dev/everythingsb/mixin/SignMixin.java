package dev.everythingsb.mixin;

import dev.everythingsb.features.ah.SearchSign;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignTextSlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Opens the search screen instead of the sign the auction house and bazaar ask you to type on. */
@Mixin(targets = "net.minecraft.client.player.LocalPlayer")
public abstract class SignMixin {
    @Inject(method = "openTextEdit", at = @At("HEAD"), cancellable = true, require = 0)
    private void everythingsb$search(SignBlockEntity sign, SignTextSlot slot, CallbackInfo info) {
        if (SearchSign.open(sign, slot)) info.cancel();
    }
}
