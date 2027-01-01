package dev.everythingsb.features.dungeon;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import bazaarhelper.BazaarData;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reward chests, at the end of a run and at Croesus: what's inside is worth, minus what the chest costs. */
public class ChestModule implements Module {
    private static final Pattern CHEST = Pattern.compile("^(Wood|Gold|Diamond|Emerald|Obsidian|Bedrock)(?: Chest)?$"), RUN = Pattern.compile("^(?:Master )?Catacombs - Flo.*");
    private static final Pattern ESSENCE = Pattern.compile("^(\\w+) Essence(?: x([\\d,]+))?$"), BOOK = Pattern.compile("^Enchanted Book \\((.+) ([IVX]+)\\)$"),
            COINS = Pattern.compile("^([\\d,]+) Coins$"), MANY = Pattern.compile("^(.+?) x([\\d,]+)$");

    /** unknown: how many things inside have no price. */
    record Chest(String name, double value, double cost, int unknown, int slot) { double profit() { return value - cost; } }

    @Override public String id() { return "chests"; }
    @Override public String name() { return "Dungeon Chest Profit"; }

    /** Worth of one line of a chest's contents, or 0 if it isn't known. */
    static double price(String line) {
        String text = line.replaceAll("[✪➊➋➌➍➎]", "").trim();
        Matcher m = ESSENCE.matcher(text);
        if (m.matches()) return Market.sell("ESSENCE_" + m.group(1).toUpperCase()) * (m.group(2) == null ? 1 : Pet.number(m.group(2)));
        m = BOOK.matcher(text);
        if (m.matches()) return book(m.group(1), Stacks.level(m.group(2)));
        m = MANY.matcher(text);
        if (m.matches()) return Market.sellByName(m.group(1)) * Pet.number(m.group(2));
        return Market.sellByName(text);
    }

    private static double book(String enchant, int level) {
        String id = enchant.toUpperCase().replace("'", "").replace(' ', '_').replace('-', '_') + "_" + level;
        for (String start : List.of("ENCHANTMENT_ULTIMATE_", "ENCHANTMENT_")) {
            String full = start + id.replaceFirst("^ULTIMATE_", "");
            if (BazaarData.product(full) != null) return Market.sell(full);
        }
        // Ultimate Wise and Ultimate Jerry keep the word in their name
        return BazaarData.product("ENCHANTMENT_" + id) != null ? Market.sell("ENCHANTMENT_" + id) : 0;
    }

    /** A chest in the Croesus menu, where the contents and cost are in its description. */
    static Chest read(String name, List<String> lore, int slot) {
        double value = 0, cost = 0;
        int unknown = 0;
        boolean inside = false;
        for (String line : lore) {
            if (line.equals("Contents") || line.startsWith("Contents:")) { inside = true; continue; }
            if (line.isBlank()) { inside = false; continue; }
            Matcher coins = COINS.matcher(line);
            if (!inside) { if (coins.matches()) cost = Pet.number(coins.group(1)); continue; }
            double worth = price(line);
            if (worth <= 0) unknown++;
            value += worth;
        }
        return new Chest(name, value, cost, unknown, slot);
    }

    private static List<Chest> chests(Containers.View v) {
        List<Chest> out = new ArrayList<>();
        if (RUN.matcher(v.title()).matches()) {
            for (int i = 0; i < v.slots().size(); i++) {
                ItemStack s = v.slots().get(i).getItem();
                if (!s.isEmpty() && CHEST.matcher(Stacks.name(s)).matches()) out.add(read(Stacks.name(s), Stacks.lore(s), i));
            }
        } else if (CHEST.matcher(v.title()).matches()) {
            double value = 0, cost = 0;
            int unknown = 0;
            boolean reward = false;
            for (var slot : v.slots()) {
                ItemStack s = slot.getItem();
                if (s.isEmpty()) continue;
                if (Stacks.name(s).equals("Open Reward Chest")) {
                    reward = true;
                    for (String l : Stacks.lore(s)) { Matcher c = COINS.matcher(l); if (c.matches()) cost = Pet.number(c.group(1)); }
                    continue;
                }
                boolean essence = ESSENCE.matcher(Stacks.name(s)).matches();
                if (!essence && Stacks.id(s).isEmpty()) continue;
                double worth = essence ? price(Stacks.name(s)) : Market.value(s);
                if (worth <= 0) unknown++;
                value += worth;
            }
            if (reward) out.add(new Chest(v.title().replace(" Chest", ""), value, cost, unknown, -1));
        }
        out.sort(Comparator.comparingDouble(Chest::profit).reversed());
        return out;
    }

    @Override
    public List<Panel.Spec> panels(Containers.View v) {
        List<Chest> chests = chests(v);
        if (chests.isEmpty()) return List.of();
        List<Tracker.Row> rows = new ArrayList<>();
        rows.add(Tracker.Row.section("BEST FIRST", "COST", "PROFIT"));
        int unknown = 0;
        for (Chest c : chests) {
            unknown += c.unknown();
            rows.add(Tracker.Row.stat(c.name(), c.cost() == 0 ? "free" : Fmt.num(c.cost()), Fmt.num(c.profit()), c.profit() > 0 ? Ui.GREEN : Ui.RED));
        }
        if (chests.size() > 1) {
            double key = Market.buy("DUNGEON_CHEST_KEY");
            Chest second = chests.get(1);
            rows.add(Tracker.Row.line());
            if (key > 0) rows.add(Tracker.Row.value("Second chest with a key", second.profit() > key ? "+" + Fmt.num(second.profit() - key) : "not worth it", second.profit() > key ? Ui.GREEN : Ui.DIM));
        }
        if (unknown > 0) rows.add(Tracker.Row.tip(unknown + " items inside have no price"));
        return List.of(new Panel.Spec("CHEST PROFIT", "", Ui.GOLD, rows));
    }

    @Override
    public void menuUnder(GuiGraphicsExtractor g, Containers.View v, int mouseX, int mouseY) {
        if (!RUN.matcher(v.title()).matches()) return;
        List<Chest> chests = chests(v);
        if (chests.isEmpty() || chests.getFirst().profit() <= 0) return;
        var slot = v.slots().get(chests.getFirst().slot());
        g.nextStratum();
        g.fill(v.left() + slot.x, v.top() + slot.y, v.left() + slot.x + 16, v.top() + slot.y + 16, 0x6030C050);
    }
}
