package dev.tidekit.features.minions;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.tidekit.core.Module;
import dev.tidekit.util.*;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import java.util.*;

/** Best minion setup. Only fetches prices while its screen is open. */
public class MinionModule implements Module {
    private InfoScreen screen;
    private boolean open;

    @Override public String id() { return "minions"; }
    @Override public String name() { return "Minion Calculator"; }

    @Override
    public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {
        node.executes(c -> {
            Screens.open(() -> screen = new InfoScreen("Best minions", Minions::ranking));
            return 1;
        });
    }

    @Override
    public void tick(Minecraft mc) {
        open = screen != null && mc.gui.screen() == screen;
        if (open) Minions.tick();
    }

    @Override public Collection<String> priceIds() { return open ? Minions.ids() : List.of(); }
}
