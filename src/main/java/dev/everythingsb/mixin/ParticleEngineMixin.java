package dev.everythingsb.mixin;

import dev.everythingsb.util.Config;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Skips explosion particles. Optional: if a game update moves this method, the switch just stops working. */
@Pseudo
@Mixin(targets = "net.minecraft.client.particle.ParticleEngine")
public class ParticleEngineMixin {
    @Inject(method = "createParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)Lnet/minecraft/client/particle/Particle;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void everythingsb$hideExplosions(ParticleOptions options, double x, double y, double z,
                                             double dx, double dy, double dz, CallbackInfoReturnable<Object> info) {
        if (!Config.INSTANCE.hideExplosions) return;
        if (options.getType() == ParticleTypes.EXPLOSION || options.getType() == ParticleTypes.EXPLOSION_EMITTER) info.setReturnValue(null);
    }
}
