package dev.everythingsb.features.attributes;

import bazaarhelper.BazaarData;
import bazaarhelper.BazaarProduct;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** In the Attribute Menu: which attributes are cheapest to level up once, or to max. */
public class AttributeModule implements Module {
    /** Shards needed for each level, 1 to 10. */
    private static final Map<Character, int[]> COSTS = Map.of(
            'C', new int[] {1, 3, 5, 6, 7, 8, 10, 14, 18, 24}, 'U', new int[] {1, 2, 3, 4, 5, 6, 7, 8, 12, 16},
            'R', new int[] {1, 2, 3, 3, 4, 4, 5, 6, 8, 12}, 'E', new int[] {1, 1, 2, 2, 3, 3, 4, 4, 5, 7},
            'L', new int[] {1, 1, 1, 2, 2, 2, 3, 3, 4, 5});
    private static final Pattern SHARD = Pattern.compile("([A-Z][A-Za-z' -]*?) Shard\\b");
    private static final Pattern CODE = Pattern.compile("\\b([CUREL])\\d{1,3}\\b");
    private static final Pattern SYPHON = Pattern.compile("(?i)syphon ([\\d,]+) more");
    private static final Pattern LEVEL = Pattern.compile("(?i)^level:? (\\d+)\\b");
    private static final Pattern NAME = Pattern.compile("^(.*?)(?: ([IVX]+|10|\\d))?$");

    private record Attribute(String name, String shard, int level, int next, int toMax) {}
    private record Offer(Attribute attribute, int shards, double cost) {}

    public record Next(String label, int shards, double cost) {}

    /** Kept with the profile, so the Upgrades tab still knows them after a restart. */
    private static List<Attribute> seen() {
        List<Attribute> out = new ArrayList<>();
        Config.INSTANCE.progress.attributes.forEach((name, a) -> out.add(new Attribute(name, a.shard, a.level, a.next, a.toMax)));
        return out;
    }

    /** Cheapest next levels. */
    public static List<Next> next(int n) {
        return seen().stream().filter(a -> a.level() < 10 && price(a.shard()) > 0)
                .map(a -> new Next(a.name() + " " + (a.level() + 1), a.next(), price(a.shard()) * a.next()))
                .sorted(Comparator.comparingDouble(Next::cost)).limit(n).toList();
    }

    private int ticks;

    @Override public String id() { return "attributes"; }
    @Override public String name() { return "Attribute Prices"; }

    @Override
    public void menuTick(Containers.View v) {
        if (!v.title().contains("Attribute Menu") || ++ticks % 5 != 0) return;
        for (var slot : v.slots()) {
            Attribute a = read(slot.getItem());
            if (a != null) {
                var saved = new Config.Attribute();
                saved.shard = a.shard();
                saved.level = a.level();
                saved.next = a.next();
                saved.toMax = a.toMax();
                Config.INSTANCE.progress.attributes.put(a.name(), saved);
                if (a.level() > 0) Config.INSTANCE.owned.add(a.shard() + " Shard");
            }
        }
    }

    /** The level on every attribute, like on pets and skills. */
    @Override
    public void menuUnder(GuiGraphicsExtractor g, Containers.View v, int mouseX, int mouseY) {
        if (!Config.INSTANCE.attributeLevels || !v.title().contains("Attribute Menu")) return;
        var font = Minecraft.getInstance().font;
        g.nextStratum();
        for (var slot : v.slots()) {
            Attribute a = read(slot.getItem());
            if (a == null) continue;
            String text = String.valueOf(a.level());
            float scale = 0.75f;
            g.pose().pushMatrix();
            g.pose().translate(v.left() + slot.x + 17 - font.width(text) * scale, v.top() + slot.y + 10);
            g.pose().scale(scale, scale);
            g.text(font, text, 0, 0, a.level() >= 10 ? Ui.GREEN : a.level() == 0 ? Ui.DIM : Ui.GOLD, true);
            g.pose().popMatrix();
        }
    }

    private static Attribute read(ItemStack stack) {
        if (stack.isEmpty()) return null;
        List<String> lore = Stacks.lore(stack);
        String shard = null;
        char rarity = 0;
        int level = -1, syphon = -1;
        for (String line : lore) {
            Matcher m = SHARD.matcher(line.replaceFirst("^Source:?", ""));
            if (shard == null && line.startsWith("Source") && m.find()) shard = m.group(1).trim();
            m = CODE.matcher(line);
            if (rarity == 0 && m.find()) rarity = m.group(1).charAt(0);
            m = SYPHON.matcher(line);
            if (m.find()) syphon = (int) Pet.number(m.group(1));
            m = LEVEL.matcher(line);
            if (m.find()) level = Integer.parseInt(m.group(1));
        }
        if (shard == null) return null;
        if (rarity == 0) for (String line : lore)
            for (String r : List.of("UNCOMMON", "COMMON", "RARE", "EPIC", "LEGENDARY"))
                if (rarity == 0 && line.toUpperCase().matches(".*\\b" + r + "\\b.*")) rarity = r.charAt(0);
        if (rarity == 0) return null;
        Matcher n = NAME.matcher(Stacks.name(stack));
        String name = n.matches() ? n.group(1) : Stacks.name(stack);
        if (level < 0) level = n.matches() && n.group(2) != null ? roman(n.group(2)) : 0;
        int[] cost = COSTS.get(rarity);
        if (level >= 10) return new Attribute(name, shard, 10, 0, 0);
        int next = syphon > 0 ? syphon : cost[level], toMax = next;
        for (int i = level + 1; i < 10; i++) toMax += cost[i];
        return new Attribute(name, shard, level, next, toMax);
    }

    private static int roman(String s) {
        if (Character.isDigit(s.charAt(0))) return Integer.parseInt(s);
        int at = List.of("I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X").indexOf(s);
        return at + 1;
    }

    /** Price of one shard, or 0 when there are no offers or the price looks manipulated. */
    private static double price(String shard) {
        String id = BazaarData.idForName(shard + " Shard");
        if (id == null) id = "SHARD_" + shard.toUpperCase().replace("'", "").replace(' ', '_').replace('-', '_');
        BazaarProduct p = BazaarData.product(id);
        if (p == null || p.instantBuy() <= 1 || p.instantSell() <= 1) return 0;
        if (p.weeklyBought() < 10 || p.instantBuy() > p.instantSell() * 10) return 0;
        return p.instantBuy();
    }

    @Override
    public List<Panel.Spec> panels(Containers.View v) {
        if (!v.title().contains("Attribute Menu")) return List.of();
        Config c = Config.INSTANCE;
        List<Offer> offers = new ArrayList<>();
        int skipped = 0;
        List<Attribute> seen = seen();
        for (Attribute a : seen) {
            if (a.level() >= 10) continue;
            int shards = c.attributesToMax ? a.toMax() : a.next();
            double price = price(a.shard());
            if (price <= 0) skipped++;
            else offers.add(new Offer(a, shards, price * shards));
        }
        offers.sort(Comparator.comparingDouble(Offer::cost));
        List<Tracker.Row> rows = new ArrayList<>();
        rows.add(Tracker.Row.value("Show", c.attributesToMax ? "TO MAX >" : "NEXT LEVEL >", Ui.GREEN)
                .onClick(() -> c.attributesToMax = !c.attributesToMax));
        rows.add(Tracker.Row.section("ATTRIBUTE", "SHARDS", "COST"));
        for (Offer o : offers.subList(0, Math.min(12, offers.size())))
            rows.add(Tracker.Row.stat(o.attribute().name() + " " + o.attribute().level(), String.valueOf(o.shards()), Fmt.num(o.cost()), Ui.GOLD)
                    .onClick(() -> { Commands.leave("bz " + o.attribute().shard() + " Shard"); }));
        rows.add(Tracker.Row.line());
        if (skipped > 0) rows.add(Tracker.Row.tip(skipped + " skipped: no offers or an odd price"));
        rows.add(Tracker.Row.tip(seen.isEmpty() ? "No attributes read yet" : "Flip through every page to compare them all. Click one to open the bazaar."));
        return List.of(new Panel.Spec("CHEAPEST ATTRIBUTES", seen.size() + " seen", Ui.PURPLE, rows, 230));
    }
}
