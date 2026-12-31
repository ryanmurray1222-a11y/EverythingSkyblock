package dev.everythingsb.helpers;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.everythingsb.core.Module;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** Example helper: /tk timer <minutes> counts down on screen. */
public class TimerHelper implements Module {
    private long end;

    @Override public String id() { return "timer"; }
    @Override public String name() { return "Timer"; }

    @Override
    public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {
        node.then(ClientCommands.argument("minutes", IntegerArgumentType.integer(1, 600)).executes(c -> {
            end = System.currentTimeMillis() + IntegerArgumentType.getInteger(c, "minutes") * 60_000L;
            return 1;
        }));
    }

    @Override
    public void tick(Minecraft mc) {
        if (end > 0 && System.currentTimeMillis() >= end) {
            end = 0;
            mc.player.sendSystemMessage(Component.literal("[SE] Timer finished"));
        }
    }

    @Override
    public void hud(GuiGraphicsExtractor g, Minecraft mc) {
        if (end == 0) return;
        long s = Math.max(0, (end - System.currentTimeMillis()) / 1000);
        g.text(mc.font, String.format("Timer %d:%02d", s / 60, s % 60), 6, 6, 0xFFFFFFFF, true);
    }
}
