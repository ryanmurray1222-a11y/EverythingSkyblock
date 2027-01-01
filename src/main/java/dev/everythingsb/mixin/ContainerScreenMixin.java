package dev.everythingsb.mixin;

import dev.everythingsb.core.Containers;
import dev.everythingsb.features.inventory.ButtonsModule;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Backup for menu clicks, in case another mod keeps Fabric's click event from reaching this one. */
@Mixin(targets = "net.minecraft.client.gui.screens.inventory.AbstractContainerScreen")
public class ContainerScreenMixin {
    @Inject(method = "mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void everythingsb$click(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> info) {
        Screen screen = (Screen) (Object) this;
        if (Containers.click(screen, event, "backup") || ButtonsModule.click(screen, event, "backup")) info.setReturnValue(true);
    }
}
