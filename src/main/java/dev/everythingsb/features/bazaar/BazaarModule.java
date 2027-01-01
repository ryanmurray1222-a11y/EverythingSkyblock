package dev.everythingsb.features.bazaar;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import bazaarhelper.BazaarTab;
import binscout.BinScoutTab;
import dev.everythingsb.core.Module;
import dev.everythingsb.core.Page;
import dev.everythingsb.util.Screens;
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
            ui.button("Bazaar Helper settings", ">", () -> Screens.open(() -> new SuitePage(new BazaarTab())));
            ui.button("BinScout auction settings", ">", () -> Screens.open(() -> new SuitePage(new BinScoutTab())));
            ui.note("Commands: /suite bazaar help and /suite binscout help");
        }));
    }
}
