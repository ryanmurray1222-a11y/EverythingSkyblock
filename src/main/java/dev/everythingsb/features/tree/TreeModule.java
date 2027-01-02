package dev.everythingsb.features.tree;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Heart of the Mountain and Forest: perk levels on the icons, what it costs to max everything and which perks to take. */
public class TreeModule implements Module {
    private static final Pattern LEVEL = Pattern.compile("^Level (\\d+)(?:/(\\d+))?$"), TIER = Pattern.compile("^Tier (\\d+)$"),
            TOKENS = Pattern.compile("Tokens? of the (?:Mountain|Forest): (\\d+)"), NUMBER = Pattern.compile("([\\d,]+) \\w+ (?:Powder|Whispers)");
    private int ticks;

    @Override public String id() { return "trees"; }
    @Override public String name() { return "Heart Trees"; }

    private static String tree(String title) {
        return title.contains("Heart of the Mountain") ? "HOTM" : title.contains("Heart of the Forest") ? "HOTF" : null;
    }

    @Override
    public void init() {
        ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
            var screen = Minecraft.getInstance().gui.screen();
            String tree = screen == null || Config.INSTANCE.disabled.contains(id()) ? null : tree(Stacks.clean(screen.getTitle().getString()));
            if (tree == null) return;
            Layouts.Perk perk = perk(tree, Stacks.name(stack));
            if (perk == null) return;
            var left = left(tree, perk);
            if (!left.isEmpty()) lines.add(Component.literal("§3[SE] §7To max: §d" + text(left)));
        });
    }

    private static Layouts.Perk perk(String tree, String name) {
        for (Layouts.Perk p : Layouts.tree(tree.equals("HOTM"))) if (p.name().equals(name)) return p;
        return null;
    }

    /** Level, maximum (same as the level once maxed) and what the next level costs. Null if it isn't a perk. */
    private static Config.Perk read(ItemStack s) {
        if (s.isEmpty()) return null;
        List<String> lore = Stacks.lore(s);
        boolean locked = lore.stream().anyMatch(l -> l.equals("Click to unlock!") || l.startsWith("Requires "));
        Config.Perk p = new Config.Perk();
        p.locked = locked;
        int cost = lore.indexOf("Cost");
        if (cost >= 0) {
            List<String> lines = new ArrayList<>();
            for (int i = cost + 1; i < lore.size() && !lore.get(i).isEmpty(); i++) lines.add(lore.get(i));
            p.cost = String.join(" + ", lines);
        }
        Matcher m = lore.isEmpty() ? null : LEVEL.matcher(lore.getFirst());
        if (m != null && m.matches()) {
            p.level = locked ? 0 : Integer.parseInt(m.group(1));
            p.max = m.group(2) == null ? p.level : Integer.parseInt(m.group(2));
            return p;
        }
        boolean perk = locked || lore.contains("ENABLED") || lore.contains("DISABLED") || lore.contains("SELECTED") || lore.contains("Click to select!");
        if (!perk) return null;
        p.level = locked ? 0 : 1;
        p.max = 1;
        return p;
    }

    @Override
    public void menuTick(Containers.View v) {
        String tree = tree(v.title());
        if (tree == null || ++ticks % 5 != 0) return;
        var progress = Config.INSTANCE.progress;
        var perks = progress.trees.computeIfAbsent(tree, k -> new HashMap<>());
        for (var slot : v.slots()) {
            ItemStack s = slot.getItem();
            if (s.isEmpty()) continue;
            Matcher t = TIER.matcher(Stacks.name(s));
            if (t.matches()) {
                int tier = Integer.parseInt(t.group(1));
                if (!Stacks.lore(s).contains("UNLOCKED")) continue;
                if (tree.equals("HOTM")) progress.hotmTier = Math.max(progress.hotmTier, tier);
                else progress.hotfTier = Math.max(progress.hotfTier, tier);
                continue;
            }
            for (String l : Stacks.lore(s)) {
                Matcher tokens = TOKENS.matcher(l);
                if (tokens.find()) progress.treeTokens.put(tree, Integer.parseInt(tokens.group(1)));
            }
            Config.Perk p = read(s);
            if (p != null) perks.put(Stacks.name(s), p);
        }
    }

    // ---- What's left and what to take

    private static Config.Perk saved(String tree, String name) { return Config.INSTANCE.progress.trees.getOrDefault(tree, Map.of()).get(name); }

    private static boolean has(String tree, String name) {
        Config.Perk p = saved(tree, name);
        return p != null && !p.locked && p.level > 0;
    }

    private static Map<String, Double> left(String tree, Layouts.Perk perk) {
        Config.Perk p = saved(tree, perk.name());
        // levels above the normal maximum come from items such as Blue Cheese
        if (p != null && (p.level >= perk.max() || p.max > 1 && p.level >= p.max)) return Map.of();
        Matcher next = NUMBER.matcher(p == null ? "" : p.cost);
        return Layouts.left(perk, tree.equals("HOTM"), p == null ? 0 : p.level, next.find() ? Pet.number(next.group(1)) : 0);
    }

    private static Map<String, Double> left(String tree, List<Layouts.Perk> perks) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (String kind : Layouts.kinds(tree.equals("HOTM"))) out.put(kind, 0.0);
        for (Layouts.Perk p : perks) left(tree, p).forEach((k, n) -> out.merge(k, n, Double::sum));
        return out;
    }

    private static String text(Map<String, Double> left) {
        List<String> out = new ArrayList<>();
        left.forEach((k, n) -> { if (n > 0) out.add(Fmt.num(n) + " " + k); });
        return String.join(" + ", out);
    }

    /** From the tab list, or -1. */
    private static double have(String kind) {
        for (String l : Place.tab) if (l.matches(".*\\b" + kind.replace(" Powder", "(?: Powder)?") + ": [\\d,.]+[kKmM]?$")) return Pet.number(l.substring(l.lastIndexOf(' ') + 1));
        return -1;
    }

    private static String goal(String tree) {
        Config c = Config.INSTANCE;
        return tree.equals("HOTM") ? Layouts.MOUNTAIN_GOALS.contains(c.hotmGoal) ? c.hotmGoal : Layouts.MOUNTAIN_GOALS.getFirst() : c.hotfEarlyBird ? Layouts.EARLY : Layouts.NORMAL;
    }

    private static void nextGoal(String tree) {
        Config c = Config.INSTANCE;
        if (tree.equals("HOTM")) c.hotmGoal = Layouts.MOUNTAIN_GOALS.get((Layouts.MOUNTAIN_GOALS.indexOf(goal(tree)) + 1) % Layouts.MOUNTAIN_GOALS.size());
        else c.hotfEarlyBird = !c.hotfEarlyBird;
        c.save();
    }

    private static int tier(String tree) {
        var p = Config.INSTANCE.progress;
        int known = tree.equals("HOTM") ? p.hotmTier : p.hotfTier;
        return known > 0 ? known : tree.equals("HOTM") ? 10 : 8;
    }

    /** What you've spent plus what you still have, or what your tier gives if the tree wasn't opened yet. */
    private static int tokens(String tree) {
        boolean mountain = tree.equals("HOTM");
        Integer free = Config.INSTANCE.progress.treeTokens.get(tree);
        int spent = (int) Layouts.tree(mountain).stream().filter(p -> !p.heart() && has(tree, p.name())).count();
        if (free != null) return free + spent;
        Config.Perk heart = saved(tree, mountain ? "Core of the Mountain" : "Center of the Forest");
        return Math.max(spent, Layouts.tokens(mountain, tier(tree), heart == null ? mountain ? 10 : 5 : heart.level));
    }

    private static Layouts.Layout layout(String tree) { return Layouts.best(tree.equals("HOTM"), goal(tree), tier(tree), tokens(tree)); }

    /** Perks in the layout that are worth levelling. The others only lead somewhere. */
    private static List<Layouts.Perk> levelled(Layouts.Layout l) { return l.perks().stream().filter(p -> !l.bridges().contains(p.name())).toList(); }

    private static List<Tracker.Row> totals(String tree) {
        List<Tracker.Row> rows = new ArrayList<>();
        rows.add(Tracker.Row.section("STILL NEEDED", "LAYOUT", "EVERY PERK"));
        var mine = left(tree, levelled(layout(tree)));
        left(tree, Layouts.tree(tree.equals("HOTM"))).forEach((kind, n) ->
                rows.add(Tracker.Row.stat(kind, mine.get(kind) <= 0 ? "done" : Fmt.num(mine.get(kind)), n <= 0 ? "done" : Fmt.num(n), Ui.PURPLE)));
        for (String kind : mine.keySet()) if (have(kind) >= 0) rows.add(Tracker.Row.stat("You have " + kind, Fmt.num(have(kind)), "", Ui.WHITE));
        return rows;
    }

    @Override
    public List<Panel.Spec> panels(Containers.View v) {
        String tree = tree(v.title());
        if (tree == null || !Config.INSTANCE.treeLayout) return List.of();
        Layouts.Layout l = layout(tree);
        List<Tracker.Row> rows = new ArrayList<>();
        rows.add(Tracker.Row.value("Best for", goal(tree).toUpperCase() + " >", Ui.GREEN).onClick(() -> nextGoal(tree)));
        rows.addAll(totals(tree));
        rows.add(Tracker.Row.line());
        List<Layouts.Perk> missing = l.perks().stream().filter(p -> !has(tree, p.name())).toList();
        rows.add(Tracker.Row.section("TAKE THESE", "TIER", ""));
        for (Layouts.Perk p : missing.subList(0, Math.min(10, missing.size())))
            rows.add(Tracker.Row.stat(p.name(), String.valueOf(p.tier()), l.bridges().contains(p.name()) ? "only level 1" : "", l.bridges().contains(p.name()) ? Ui.DIM : Ui.GREEN));
        if (missing.isEmpty()) rows.add(Tracker.Row.tip("You have every perk in this layout"));
        else if (missing.size() > 10) rows.add(Tracker.Row.tip(missing.size() - 10 + " more"));
        List<String> extra = Layouts.tree(tree.equals("HOTM")).stream().filter(p -> has(tree, p.name()) && !l.has(p.name())).map(Layouts.Perk::name).toList();
        if (!extra.isEmpty() && !missing.isEmpty()) rows.add(Tracker.Row.tip("Not in it: " + String.join(", ", extra)));
        rows.add(Tracker.Row.tip("Green border: in the layout. Gray: only a way to reach others, leave it at level 1."));
        return List.of(new Panel.Spec(tree.equals("HOTM") ? "MOUNTAIN LAYOUT" : "FOREST LAYOUT", tokens(tree) + " tokens", Ui.PURPLE, rows, 210));
    }

    @Override
    public void menuUnder(GuiGraphicsExtractor g, Containers.View v, int mouseX, int mouseY) {
        String tree = tree(v.title());
        if (tree == null) return;
        var font = Minecraft.getInstance().font;
        g.nextStratum();
        Layouts.Layout l = Config.INSTANCE.treeLayout ? layout(tree) : null;
        for (var slot : v.slots()) {
            ItemStack s = slot.getItem();
            if (s.isEmpty()) continue;
            if (l != null && l.has(Stacks.name(s))) {
                int x = v.left() + slot.x, y = v.top() + slot.y, color = l.bridges().contains(Stacks.name(s)) ? 0xFF8A93A5 : Ui.GREEN;
                g.fill(x - 1, y - 1, x + 17, y, color);
                g.fill(x - 1, y + 16, x + 17, y + 17, color);
                g.fill(x - 1, y, x, y + 16, color);
                g.fill(x + 16, y, x + 17, y + 16, color);
            }
            if (!Config.INSTANCE.treeLevels) continue;
            Config.Perk p = read(s);
            // perks without levels don't need a number
            if (p == null || p.locked || p.max == 1 && !Stacks.lore(s).getFirst().startsWith("Level")) continue;
            String text = String.valueOf(p.level);
            float scale = 0.75f;
            g.pose().pushMatrix();
            g.pose().translate(v.left() + slot.x + 17 - font.width(text) * scale, v.top() + slot.y + 10);
            g.pose().scale(scale, scale);
            g.text(font, text, 0, 0, p.level >= p.max ? Ui.GREEN : Ui.GOLD, true);
            g.pose().popMatrix();
        }
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Heart Trees", ui -> {
            Config c = Config.INSTANCE;
            ui.header("Heart trees");
            ui.toggle("Layout and totals in the menus", c.treeLayout, () -> c.treeLayout = !c.treeLayout);
            if (ui.searching()) return;
            for (String tree : List.of("HOTF", "HOTM")) {
                ui.header(tree.equals("HOTM") ? "Heart of the Mountain" : "Heart of the Forest");
                if (!c.progress.trees.containsKey(tree)) ui.note("Open it in game once, every row, to count what you already have.");
                ui.button("Best layout for", goal(tree), () -> nextGoal(tree));
                var mine = left(tree, levelled(layout(tree)));
                left(tree, Layouts.tree(tree.equals("HOTM"))).forEach((kind, n) ->
                        ui.line(kind + " to max", Fmt.num(mine.get(kind)) + " for the layout, " + Fmt.num(n) + " for every perk", Ui.PURPLE));
                Layouts.Layout l = layout(tree);
                for (int tier = tier(tree); tier > 0; tier--) {
                    List<String> row = new ArrayList<>();
                    for (Layouts.Perk p : l.perks()) if (p.tier() == tier) row.add((has(tree, p.name()) ? "§a" : l.bridges().contains(p.name()) ? "§8" : "§f") + p.name());
                    if (!row.isEmpty()) ui.note("§7Tier " + tier + ": " + String.join("§7, ", row));
                }
            }
            ui.note("§aGreen§7 is unlocked, §8gray§7 only leads to other perks. The mod picks the set itself from how much each perk helps and how many tokens you have."
                    + " Early Bird only works on your first 250 trees a day, so switch after those. The Mountain has no perk like it.");
        }));
    }
}
