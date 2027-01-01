package dev.everythingsb.features.money;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.features.slayer.SlayerModule;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import java.util.*;

/** Your own coins per hour for mining, foraging, fishing and slayers, from everything recorded so far at current prices. */
public class MoneyModule implements Module {
    @Override public String id() { return "money"; }
    @Override public String name() { return "Best Coins per Hour"; }

    public static List<Rates.Spot> ranking(String activity) {
        if (activity.equals("fishing")) return dev.everythingsb.features.fishing.FishingTracker.spots();
        return activity.equals("slayer") ? SlayerModule.ranking() : Rates.ranking(activity);
    }

    /** "Crystal Hollows 12.00M/h", or null without enough data. */
    public static String best(String activity) {
        var list = ranking(activity);
        return list.isEmpty() ? null : list.getFirst().name() + " " + Fmt.num(list.getFirst().perHour()) + "/h";
    }

    @Override
    public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {
        node.executes(c -> { Menu.open("Best money"); return 1; });
    }

    @Override public void shutdown() { Rates.save(); BazaarLog.save(); }

    private static void list(Ui ui, String title, List<Rates.Spot> spots) {
        ui.header(title);
        if (spots.isEmpty()) ui.note("Nothing yet. It needs about five minutes in one place.");
        double top = spots.isEmpty() ? 1 : Math.max(1, spots.getFirst().perHour());
        int rank = 1;
        for (var s : spots) {
            ui.card("#" + rank + " " + s.name(), Fmt.num(s.perHour()) + "/h", "From " + s.ms() / 60_000 + " minutes"
                    + (s.ms() < 1_800_000 ? ". Short sample, so this can still change a lot." : "."), rank == 1 ? Ui.GOLD : Ui.ACCENT, (float) Math.max(0, s.perHour() / top));
            rank++;
        }
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Best money", ui -> {
            List<Rates.Spot> all = new ArrayList<>();
            for (String a : List.of("mining", "foraging", "fishing", "slayer")) for (var s : ranking(a))
                all.add(new Rates.Spot(Market.title(a) + ": " + s.name(), s.perHour(), s.ms()));
            all.sort(Comparator.comparingDouble(Rates.Spot::perHour).reversed());
            list(ui, "Best of everything", all.subList(0, Math.min(3, all.size())));
            list(ui, "Mining", ranking("mining"));
            list(ui, "Foraging", ranking("foraging"));
            list(ui, "Fishing, after bait", ranking("fishing"));
            list(ui, "Slayer, after quest costs", ranking("slayer"));
            ui.note("Your own past rates, valued at today's prices.");
        }));
    }
}
