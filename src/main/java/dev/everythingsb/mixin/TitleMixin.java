package dev.everythingsb.mixin;

import dev.everythingsb.features.kuudra.KuudraModule;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The bar shown while picking up a Kuudra crate. Optional: without it, there's only no countdown for the pearl. */
@Mixin(ClientPacketListener.class)
public class TitleMixin {
    @Inject(method = "setTitleText", at = @At("RETURN"), require = 0)
    private void everythingsb$title(ClientboundSetTitleTextPacket packet, CallbackInfo info) { KuudraModule.title(packet.text().getString()); }

    @Inject(method = "setSubtitleText", at = @At("RETURN"), require = 0)
    private void everythingsb$subtitle(ClientboundSetSubtitleTextPacket packet, CallbackInfo info) { KuudraModule.title(packet.text().getString()); }
}
