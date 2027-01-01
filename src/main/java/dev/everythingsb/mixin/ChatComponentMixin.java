package dev.everythingsb.mixin;

import dev.everythingsb.features.chat.ChatLines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells shift click to copy where the chat is. */
@Mixin(targets = "net.minecraft.client.gui.components.ChatComponent")
public abstract class ChatComponentMixin {
    @Inject(method = "tick()V", at = @At("HEAD"), require = 0)
    private void everythingsb$remember(CallbackInfo info) { ChatLines.current = this; }
}
