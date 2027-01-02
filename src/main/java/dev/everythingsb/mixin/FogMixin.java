package dev.everythingsb.mixin;

import dev.everythingsb.util.Config;
import dev.everythingsb.util.Place;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Clears the fog on the Crimson Isle. Fog this close comes from lava or blindness and stays. Optional. */
@Mixin(FogRenderer.class)
public class FogMixin {
    private static final float CLOSE = 12, FAR = 100_000;

    @Inject(method = "setupFog", at = @At("RETURN"), require = 0)
    private void everythingsb$crimson(CallbackInfoReturnable<FogData> info) {
        if (!Config.INSTANCE.hideCrimsonFog || !Place.area.contains("Crimson Isle")) return;
        FogData fog = info.getReturnValue();
        if (fog == null || fog.environmentalEnd < CLOSE) return;
        fog.environmentalStart = fog.renderDistanceStart = FAR;
        fog.environmentalEnd = fog.renderDistanceEnd = FAR * 2;
    }
}
