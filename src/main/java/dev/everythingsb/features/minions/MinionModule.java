package dev.everythingsb.features.minions;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import java.util.*;

/** Best minion setup. Only fetches prices while its tab is open. */
public class MinionModule implements Module {
    private boolean open;

    @Override public String id() { return "minions"; }
    @Override public String name() { return "Minion Calculator"; }

    @Override
    public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {
        node.executes(c -> { Menu.open("Minions"); return 1; });
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Minions", ui -> {
            ui.header("Best minions, coins per day");
            int have = Minions.loaded(), need = Minions.ids().size();
            if (have < need) ui.card("Loading prices", have + "/" + need, "Numbers will change.", Ui.PURPLE, (float) have / need);
            var rows = Minions.ranking();
            double top = rows.isEmpty() ? 1 : Math.max(1, rows.getFirst().coins());
            int rank = 1;
            for (var r : rows) {
                ui.card("#" + rank + "  " + r.name(), String.format("%,.0f", r.coins()),
                        r.fuel() + " + " + r.upgrade() + " + Compactor" + (r.spike() ? " (price spike capped)" : ""),
                        rank == 1 ? Ui.GOLD : Ui.ACCENT, (float) Math.max(0, r.coins() / top));
                rank++;
            }
            ui.note("Per minion at tier XI. Only these five are compared. Setup cost is not included.");
        }));
    }

    @Override
    public void tick(Minecraft mc) {
        open = mc.gui.screen() instanceof MenuScreen menu && menu.page().equals("Minions");
        if (open) Minions.tick();
    }

    @Override public Collection<String> priceIds() { return open ? Minions.ids() : List.of(); }
}
