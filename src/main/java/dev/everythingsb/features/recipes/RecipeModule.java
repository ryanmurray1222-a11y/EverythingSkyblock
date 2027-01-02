package dev.everythingsb.features.recipes;

import bazaarhelper.Recipe;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.features.commands.ShortcutModule;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.world.item.ItemStack;
import java.util.*;

/** Craft cost, sell price and profit, beside recipe menus and on the Recipes tab. */
public class RecipeModule implements Module {
    private static final int[] GRID = {10, 11, 12, 19, 20, 21, 28, 29, 30}, FILLER = {13, 14, 15, 16, 31, 32, 33, 34};
    private static final int OUTPUT = 25;
    private static Map<String, Recipe> byOutput;

    private String last = "";
    private int amount = 1;

    @Override public String id() { return "recipe"; }
    @Override public String name() { return "Recipe Prices"; }

    private static Map<String, Recipe> recipes() {
        if (byOutput == null) {
            byOutput = new HashMap<>();
            for (Recipe r : Recipe.all()) byOutput.putIfAbsent(r.output(), r);
        }
        return byOutput;
    }

    /** Cheapest way to get one: buy it, or craft it from parts. 0 if unknown. */
    private static double cheapest(String id, Set<String> parents) {
        double buy = Market.buy(id);
        Recipe r = recipes().get(id);
        if (r == null || parents.size() > 8 || !parents.add(id)) return buy;
        double craft = 0;
        for (var e : r.ingredients().entrySet()) {
            double one = cheapest(e.getKey(), parents);
            if (one <= 0) { craft = 0; break; }
            craft += one * e.getValue() / Math.max(1, r.count());
        }
        parents.remove(id);
        return craft > 0 && (buy <= 0 || craft < buy) ? craft : buy;
    }

    /** Cheapest way to get one, bought or crafted. 0 if unknown. */
    public static double cheapest(String id) { return cheapest(id, new HashSet<>()); }

    private static List<Tracker.Row> rows(Map<String, Integer> parts, String output, int count, double outputValue, int times) {
        List<Tracker.Row> rows = new ArrayList<>();
        rows.add(Tracker.Row.section("INGREDIENTS", "EACH", "TOTAL"));
        double total = 0, cheapest = 0;
        boolean missing = false;
        for (var e : parts.entrySet()) {
            double each = Market.buy(e.getKey()), low = cheapest(e.getKey(), new HashSet<>(Set.of(output)));
            int n = e.getValue() * times;
            if (low <= 0) missing = true;
            total += (each > 0 ? each : low) * n;
            cheapest += low * n;
            rows.add(Tracker.Row.stat(n + "x " + Market.name(e.getKey()), each > 0 ? Fmt.num(each) : "-",
                    each > 0 ? Fmt.num(each * n) : low > 0 ? "craft " + Fmt.num(low * n) : "no price", Ui.WHITE).onClick(() -> {
                        Map<String, Integer> all = new LinkedHashMap<>();
                        parts.forEach((id, one) -> all.put(id, one * times));
                        RecipePin.pin(output, count * times, all);
                        Commands.find(e.getKey());
                    }));
        }
        double sells = outputValue * count * times;
        rows.add(Tracker.Row.tip("Click an item to find it on the bazaar or AH. This stays on screen until you've crafted it"));
        rows.add(Tracker.Row.line());
        rows.add(Tracker.Row.value("Buy every ingredient", Fmt.num(total) + (missing ? "+" : ""), Ui.GOLD));
        if (cheapest < total * 0.99) rows.add(Tracker.Row.value("Craft cheaper parts yourself", Fmt.num(cheapest) + (missing ? "+" : ""), Ui.GOLD));
        rows.add(Tracker.Row.value("Sells for", sells > 0 ? Fmt.num(sells) : "unknown", Ui.WHITE));
        if (sells > 0 && !missing) rows.add(Tracker.Row.value("Profit before tax", Fmt.num(sells - cheapest), sells >= cheapest ? Ui.GREEN : Ui.RED));
        if (missing) rows.add(Tracker.Row.tip("Some ingredients have no price, so the cost is at least this much"));
        return rows;
    }

    /** If the menu is laid out differently but named after an item: that item's recipe from the saved list. */
    private List<Panel.Spec> saved(Containers.View v) {
        var m = java.util.regex.Pattern.compile("^(.+?) Recipe$").matcher(v.title());
        Recipe r = m.matches() ? recipes().get(Market.idFor(m.group(1))) : null;
        if (r == null) return List.of();
        last = r.output();
        return List.of(new Panel.Spec("RECIPE COST", r.count() > 1 ? "makes " + r.count() : "", Ui.GOLD,
                rows(new TreeMap<>(r.ingredients()), r.output(), r.count(), Market.sell(r.output()), 1)));
    }

    @Override
    public List<Panel.Spec> panels(Containers.View v) {
        // Lists of recipes fill the whole menu. A page for one item has a 3x3 grid, one result and filler in between.
        if (v.slots().size() < 45 || v.title().matches("(?i).*(auction|bazaar|craft item|storage|backpack|ender chest).*")) return List.of();
        ItemStack out = v.slots().get(OUTPUT).getItem();
        String id = Stacks.id(out);
        boolean filler = Arrays.stream(FILLER).allMatch(i -> !v.slots().get(i).getItem().isEmpty() && Stacks.id(v.slots().get(i).getItem()).isEmpty());
        if (id.isEmpty() || !filler) return saved(v);
        Map<String, Integer> parts = new LinkedHashMap<>();
        for (int i : GRID) {
            ItemStack s = v.slots().get(i).getItem();
            if (s.isEmpty() || Stacks.name(s).isBlank()) continue;
            String part = Stacks.id(s);
            parts.merge(part.isEmpty() ? Market.idFor(Stacks.name(s).replaceAll(" x\\d+$", "")) : part, s.getCount(), Integer::sum);
        }
        if (parts.isEmpty()) return saved(v);
        last = id;
        return List.of(new Panel.Spec("RECIPE COST", out.getCount() > 1 ? "makes " + out.getCount() : "", Ui.GOLD,
                rows(parts, id, out.getCount(), Market.sell(id), 1)));
    }

    @Override
    public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {
        node.executes(c -> { Menu.open("Recipes"); return 1; })
            .then(ClientCommands.argument("item", StringArgumentType.greedyString())
                .suggests((c, b) -> ShortcutModule.suggest(b, recipes().keySet().stream().map(Market::name).toList()))
                .executes(c -> {
                    last = Market.idFor(StringArgumentType.getString(c, "item"));
                    Menu.open("Recipes");
                    return 1;
                }));
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Recipes", ui -> {
            ui.header("Recipe price calculator");
            Recipe r = recipes().get(last);
            if (r == null) {
                ui.note(last.isEmpty() ? "Open any recipe in game, or type /se recipe and an item name (Tab finishes it)."
                        : "No recipe saved for " + Market.name(last) + ". Open it in game to see its cost there.");
                return;
            }
            ui.button("Crafts", String.valueOf(amount), () -> amount = amount >= 64 ? 1 : amount * 2);
            for (var row : rows(new TreeMap<>(r.ingredients()), last, r.count(), Market.sell(last), amount)) {
                switch (row.kind()) {
                    case SECTION -> ui.header(Market.name(last));
                    case TIP -> ui.note(row.text());
                    case LINE -> {}
                    default -> {
                        if (row.remove() != null) ui.link(row.text(), row.right(), row.valueColor(), row.remove());
                        else ui.line(row.text(), row.right(), row.valueColor());
                    }
                }
            }
            if (r.requires() != null && !r.requires().isBlank()) ui.note("Needs " + r.requires());
        }));
    }
}
