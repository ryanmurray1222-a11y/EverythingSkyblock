package dev.everythingsb.features.forge;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import java.util.*;

/** The five most profitable Dwarven Forge recipes. Recipes, times and sale numbers come live from SkyCofl. */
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
        next = System.currentTimeMillis() + 600_000;
        Market.request("https://sky.coflnet.com/api/flip/forge").thenAccept(json -> {
            List<Recipe> out = new ArrayList<>();
            for (JsonElement e : json.getAsJsonArray()) {
                JsonObject o = e.getAsJsonObject(), craft = o.getAsJsonObject("craftData");
                Map<String, Integer> parts = new LinkedHashMap<>();
                for (JsonElement i : craft.getAsJsonArray("ingredients"))
                    parts.merge(i.getAsJsonObject().get("itemId").getAsString(), i.getAsJsonObject().get("count").getAsInt(), Integer::sum);
                List<String> needs = new ArrayList<>();
                if (o.has("requirements") && o.get("requirements").isJsonObject())
                    o.getAsJsonObject("requirements").entrySet().forEach(r -> needs.add(r.getKey() + " " + r.getValue().getAsString()));
                int seconds = (int) number(o, "duration");
                if (seconds > 0) out.add(new Recipe(craft.get("itemId").getAsString(), Stacks.clean(craft.get("itemName").getAsString()), seconds,
                        (int) number(o, "requiredHotMLevel"), number(craft, "craftCost"),
                        // the lower of the two, so one overpriced listing doesn't win
                        number(craft, "median") > 0 ? Math.min(number(craft, "sellPrice"), number(craft, "median")) : 0,
                        number(craft, "volume"), parts, String.join(", ", needs)));
            }
            recipes = out;
            failed = false;
        }).exceptionally(e -> { failed = true; next = System.currentTimeMillis() + 60_000; return null; });
    }

    private static double number(JsonObject o, String key) { return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsDouble() : 0; }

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
        best = recipes.stream().filter(r -> r.sells() > 0 && r.perDay() > 0 && (hotm == 0 || r.hotm() <= hotm)).map(ForgeModule::work)
                .filter(r -> r.profit() > 0)
                .sorted(Comparator.comparingDouble(Config.INSTANCE.forgeByItem ? Result::profit : (Result r) -> r.perHour()).reversed())
                .limit(5).toList();
        return best;
    }

    private static String time(int seconds) {
        seconds = (int) (seconds * (1 - quickForge()));
        return seconds < 60 ? seconds + "s" : seconds < 3600 ? seconds / 60 + "m" : seconds / 3600 + "h" + (seconds % 3600 >= 60 ? " " + seconds % 3600 / 60 + "m" : "");
    }

    private static String sort() { return Config.INSTANCE.forgeByItem ? "PROFIT PER ITEM >" : "PROFIT PER HOUR >"; }
    private void toggle() { Config.INSTANCE.forgeByItem = !Config.INSTANCE.forgeByItem; computed = 0; }

    @Override
    public List<Panel.Spec> panels(Containers.View v) {
        if (!v.title().matches("(?i)^(the )?forge.*|.*\\b(refine ore|item casting|forging|refining)\\b.*")) return List.of();
        wanted = true;
        List<Tracker.Row> rows = new ArrayList<>();
        rows.add(Tracker.Row.value("Sort by", sort(), Ui.GREEN).onClick(this::toggle));
        rows.add(Tracker.Row.section("BEST FORGES", "PROFIT", "PER HOUR"));
        for (Result r : best()) rows.add(Tracker.Row.stat(r.recipe().name() + " §8" + time(r.recipe().seconds()),
                Fmt.num(r.profit()), Fmt.num(r.perHour()), Ui.GOLD));
        if (best().isEmpty()) rows.add(Tracker.Row.tip(failed ? "Couldn't load recipes, trying again in a minute" : "Loading recipes..."));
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
            if (best().isEmpty()) ui.note(failed ? "Couldn't load recipes, trying again in a minute." : "Loading recipes...");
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
