package dev.everythingsb.features.forge;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import java.util.*;

/** The five most profitable Dwarven Forge recipes. Recipes come from the NotEnoughUpdates item data, prices and sales from Hypixel. */
public class ForgeModule implements Module {
    private static final double TAX = 0.02;
    private record Recipe(String id, String name, int seconds, int hotm, double craftCost, double sells, double perDay,
                          Map<String, Integer> parts, String needs) {}
    private record Result(Recipe recipe, double cost, double profit, double perHour) {}

    private static volatile List<Recipe> recipes = List.of();
    private static long next;
    private static boolean failed;
    private List<Result> best = List.of();
    private long computed;
    private boolean wanted;

    @Override public String id() { return "forge"; }
    @Override public String name() { return "Forge Profit"; }

    @Override
    public void tick(Minecraft mc) {
        if (mc.gui.screen() instanceof MenuScreen m && m.page().equals("Forge")) wanted = true;
        if (!wanted || System.currentTimeMillis() < next) return;
        wanted = false;
        next = System.currentTimeMillis() + 60_000;
        List<Recipe> out = new ArrayList<>();
        for (Saved s : saved()) {
            double sells, perDay;
            var product = bazaarhelper.BazaarData.product(s.output());
            if (product != null) {
                sells = product.instantSell();
                perDay = product.weeklyBought() / 7.0;
            } else {
                var sold = binscout.AuctionData.average(s.output());
                double asking = Market.buy(s.output());
                // the lower of the two, so one overpriced listing doesn't win
                sells = sold == null ? asking : asking <= 0 ? sold.median() : Math.min(asking, sold.median());
                // without sales to go by, count on selling one a day
                perDay = sold == null ? 1 : sold.salesPerDay();
            }
            out.add(new Recipe(s.output(), s.name(), s.seconds(), s.hotm(), 0, sells * s.count(), perDay / s.count(), s.ingredients(), s.requires().isEmpty() ? "nothing special" : s.requires()));
        }
        recipes = out;
        computed = 0;
    }

    private record Saved(String output, String name, int count, int seconds, int hotm, String requires, Map<String, Integer> ingredients) {}
    private static List<Saved> saved;

    private List<Saved> saved() {
        if (saved == null) {
            try (var in = new java.io.InputStreamReader(Objects.requireNonNull(getClass().getResourceAsStream("/bazaarhelper/forge.json")), java.nio.charset.StandardCharsets.UTF_8)) {
                saved = List.of(new com.google.gson.Gson().fromJson(in, Saved[].class));
            } catch (Exception e) {
                System.err.println("[everythingsb] forge recipes: " + e);
                failed = true;
                saved = List.of();
            }
        }
        return saved;
    }

    /** 30% at Quick Forge 20, as read from your Heart of the Mountain. */
    private static double quickForge() {
        var perk = Config.INSTANCE.progress.trees.getOrDefault("HOTM", Map.of()).get("Quick Forge");
        return perk == null || perk.level <= 0 ? 0 : perk.level >= 20 ? 0.30 : 0.10 + perk.level * 0.005;
    }

    private static Result work(Recipe r) {
        double cost = 0;
        for (var p : r.parts().entrySet()) {
            double each = p.getKey().equals("SKYBLOCK_COIN") ? 1 : Market.buy(p.getKey());
            if (each <= 0) { cost = r.craftCost(); break; }
            cost += each * p.getValue();
        }
        double profit = r.sells() * (1 - TAX) - cost, hours = r.seconds() * (1 - quickForge()) / 3600;
        // a 30 second recipe is only worth what people actually buy in an hour
        double crafts = Math.min(1 / hours, r.perDay() / 24);
        return new Result(r, cost, profit, profit * crafts);
    }

    private List<Result> best() {
        if (System.currentTimeMillis() - computed < 3000) return best;
        computed = System.currentTimeMillis();
        int hotm = Config.INSTANCE.progress.hotmTier;
        best = recipes.stream().filter(r -> r.sells() > 0 && r.perDay() > 0 && r.seconds() >= Config.INSTANCE.forgeMinMinutes * 60 && (hotm == 0 || r.hotm() <= hotm)).map(ForgeModule::work)
                .filter(r -> r.profit() > 0)
                .sorted(Comparator.comparingDouble(Config.INSTANCE.forgeByItem ? Result::profit : (Result r) -> r.perHour()).reversed())
                .limit(5).toList();
        return best;
    }

    private static String time(int seconds) {
        seconds = (int) (seconds * (1 - quickForge()));
        return seconds < 60 ? seconds + "s" : seconds < 3600 ? seconds / 60 + "m" : seconds / 3600 + "h" + (seconds % 3600 >= 60 ? " " + seconds % 3600 / 60 + "m" : "");
    }

    private static String empty() {
        return failed ? "Couldn't load recipes, trying again in a minute" : recipes.isEmpty() ? "Loading recipes" : "No profitable forge is this long right now";
    }

    private static String sort() { return Config.INSTANCE.forgeByItem ? "PROFIT PER ITEM >" : "PROFIT PER HOUR >"; }
    private static final int[] SHORTEST = {0, 10, 30, 60, 240, 480};
    private static String shortest() {
        int m = Config.INSTANCE.forgeMinMinutes;
        return m == 0 ? "OFF" : m < 60 ? "UNDER " + m + "M" : "UNDER " + m / 60 + "H";
    }
    private void nextShortest() {
        int at = 0;
        for (int i = 0; i < SHORTEST.length; i++) if (SHORTEST[i] == Config.INSTANCE.forgeMinMinutes) at = i;
        Config.INSTANCE.forgeMinMinutes = SHORTEST[(at + 1) % SHORTEST.length];
        computed = 0;
    }
    private void toggle() { Config.INSTANCE.forgeByItem = !Config.INSTANCE.forgeByItem; computed = 0; }

    @Override
    public List<Panel.Spec> panels(Containers.View v) {
        if (!v.title().matches("(?i)^(the )?forge.*|.*\\b(refine ore|item casting|forging|refining)\\b.*")) return List.of();
        wanted = true;
        List<Tracker.Row> rows = new ArrayList<>();
        rows.add(Tracker.Row.value("Sort by", sort(), Ui.GREEN).onClick(this::toggle));
        rows.add(Tracker.Row.value("Ignore forges", shortest() + " >", Ui.GREEN).onClick(this::nextShortest));
        rows.add(Tracker.Row.section("BEST FORGES", "PROFIT", "PER HOUR"));
        for (Result r : best()) rows.add(Tracker.Row.stat(r.recipe().name() + " §8" + time(r.recipe().seconds()),
                Fmt.num(r.profit()), Fmt.num(r.perHour()), Ui.GOLD));
        if (best().isEmpty()) rows.add(Tracker.Row.tip(empty()));
        return List.of(new Panel.Spec("FORGE PROFIT", "", Ui.GOLD, rows));
    }

    @Override
    public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {
        node.executes(c -> { Menu.open("Forge"); return 1; });
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Forge", ui -> {
            ui.header("Most profitable forges");
            ui.button("Sort by", sort(), this::toggle);
            ui.button("Ignore short forges", shortest(), this::nextShortest);
            if (best().isEmpty()) ui.note(empty() + ".");
            int rank = 1;
            for (Result r : best()) {
                List<String> parts = new ArrayList<>();
                r.recipe().parts().forEach((id, n) -> parts.add(id.equals("SKYBLOCK_COIN") ? Fmt.num(n) + " coins" : n + "x " + Market.name(id)));
                ui.card("#" + rank++ + " " + r.recipe().name(), Fmt.num(r.profit()) + " each", time(r.recipe().seconds()) + ", " + Fmt.num(r.perHour())
                        + "/h per slot. Costs " + Fmt.num(r.cost()) + ": " + String.join(", ", parts) + ". Needs " + r.recipe().needs()
                        + ". Sells about " + Fmt.num(r.recipe().perDay()) + " a day.", rank == 2 ? Ui.GOLD : Ui.ACCENT, -1);
            }
            int hotm = Config.INSTANCE.progress.hotmTier;
            ui.note((hotm == 0 ? "Open your Heart of the Mountain once (every row) to hide recipes you can't make yet and count Quick Forge. "
                    : "Only recipes for HotM " + hotm + " or lower, with Quick Forge at " + Math.round(quickForge() * 100) + "%. ")
                    + "Buys ingredients instantly and takes 2% tax. Per hour is limited by how many sell in a day.");
        }));
    }
}
