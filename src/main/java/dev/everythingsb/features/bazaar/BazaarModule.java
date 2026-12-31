package dev.everythingsb.features.bazaar;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.everythingsb.core.Module;
import dev.everythingsb.core.Page;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import skysuite.SkySuite;
import java.util.List;

/** Puts the Bazaar Helper and BinScout settings in the /se menu. Their code starts from skysuite.SkySuite. */
public class BazaarModule implements Module {
    @Override public String id() { return "bazaar"; }
    @Override public String name() { return "Bazaar and AH"; }
    @Override public boolean canDisable() { return false; }

    @Override
    public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {
        node.executes(c -> SkySuite.open(SkySuite.BAZAAR));
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Bazaar + AH", ui -> {
            ui.header("Bazaar and auction house");
            ui.button("Bazaar Helper settings", ">", () -> SkySuite.open(SkySuite.BAZAAR));
            ui.button("BinScout auction settings", ">", () -> SkySuite.open(SkySuite.BINSCOUT));
            ui.note("Commands: /suite bazaar help and /suite binscout help");
        }));
    }
}
