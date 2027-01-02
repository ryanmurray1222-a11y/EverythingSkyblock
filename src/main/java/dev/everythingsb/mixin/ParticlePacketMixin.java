package dev.everythingsb.mixin;

import dev.everythingsb.features.mining.Compass;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The trail a Wishing Compass draws. Optional: without it, the map just can't use the compass. */
@Mixin(ClientPacketListener.class)
public class ParticlePacketMixin {
    @Inject(method = "handleParticleEvent", at = @At("RETURN"), require = 0)
    private void everythingsb$particle(ClientboundLevelParticlesPacket packet, CallbackInfo info) {
        Compass.particle(packet.particle().getType(), packet.x(), packet.y(), packet.z());
    }
}
