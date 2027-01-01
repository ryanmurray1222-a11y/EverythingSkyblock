package dev.everythingsb.features.ah;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.features.recipes.RecipeModule;
import dev.everythingsb.util.*;
import bazaarhelper.Recipe;
import net.minecraft.world.item.ItemStack;
import java.util.*;

/** In the Accessory Bag: the cheapest ways to gain Accessory Power, counting upgrades and recombobulators. */
public class AccessoryModule implements Module {
    /** Accessory Power for common, uncommon, rare, epic, legendary, mythic. Special gives none since November 2026. */
    private static final int[] POWER = {3, 5, 8, 12, 16, 22};
    private static final List<String> TIERS = List.of("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC");
    /** Upgrade lines whose names don't show it. */
    private static final String[][] LINES = {{"CAT_TALISMAN", "LYNX_TALISMAN", "CHEETAH_TALISMAN"},
            {"SHADY_RING", "CROOKED_ARTIFACT", "SEAL_OF_THE_FAMILY"}};
    private static final String RECOMB = "RECOMBOBULATOR_3000";

    /** fresh: it starts a new line, so it needs a free slot in the bag. */
    public record Option(String id, String label, int gain, double cost, boolean fresh) {
        double each() { return cost / gain; }
    }

    private static List<Option> options = List.of();
    private static long computed;
    private static final int PER_PAGE = 10;
    private static int total, hidden, page;
    private static final java.util.regex.Pattern SLOTS = java.util.regex.Pattern.compile("Accessory Bag Slots: (\\d+)/(\\d+)");
    private int ticks;

    /** Best next ones, after the bag has been opened. */
    public static List<Option> next(int n) {
        if (Config.INSTANCE.accessoryRarity.isEmpty()) return List.of();
        if (System.currentTimeMillis() - computed > 3000) compute();
        return options.subList(0, Math.min(n, options.size()));
    }

    @Override public String id() { return "accessories"; }
    @Override public String name() { return "Cheapest Accessory Power"; }

    static int power(int tier) { return tier < 0 || tier >= POWER.length ? 0 : POWER[tier]; }

    /** Rarity from the item's last line, which includes a recombobulator. */
    private static int rarity(ItemStack s, int base) {
        List<String> lore = Stacks.lore(s);
        for (int i = lore.size() - 1; i >= 0; i--) {
            var m = java.util.regex.Pattern.compile("\\b(UNCOMMON|COMMON|RARE|EPIC|LEGENDARY|MYTHIC)\\b.*ACCESSORY").matcher(lore.get(i));
            if (m.find()) return TIERS.indexOf(m.group(1));
        }
        return base + (Stacks.data(s).getIntOr("rarity_upgrades", 0) > 0 ? 1 : 0);
    }

    @Override
    public void menuTick(Containers.View v) {
        if (!v.title().contains("Accessory Bag") || ++ticks % 5 != 0) return;
        for (var slot : v.slots()) {
            ItemStack s = slot.getItem();
            if (s.isEmpty()) continue;
            var progress = Config.INSTANCE.progress;
            List<String> lore = Stacks.lore(s);
            for (String l : lore) {
                var m = SLOTS.matcher(l);
                if (m.find()) { progress.bagUsed = Integer.parseInt(m.group(1)); progress.bagSize = Integer.parseInt(m.group(2)); }
            }
            String id = Stacks.id(s), tier = Market.accessoryTiers().get(id);
            if (!Stacks.ownedInBag(s)) {
                // missing ones are gray dye with "... Game Stage" on the first line
                if (!lore.isEmpty() && lore.getFirst().endsWith("Game Stage")) progress.missingAccessories.add(Stacks.name(s));
                continue;
            }
            progress.missingAccessories.remove(Stacks.name(s));
            int rarity = rarity(s, tier == null ? -1 : TIERS.indexOf(tier));
            if (rarity >= 0) Config.INSTANCE.accessoryRarity.put(id, rarity);
            // recombobulated ones have a symbol either side of the rarity, and some upgrade by themselves
            if (Stacks.data(s).getIntOr("rarity_upgrades", 0) > 0 || lore.stream().anyMatch(l -> l.matches("^\\S (COMMON|UNCOMMON|RARE|EPIC|LEGENDARY|MYTHIC) .*ACCESSORY \\S$") || l.contains("next") && l.contains("rarity")))
                Config.INSTANCE.owned.add("recomb:" + id);
        }
    }

    private static String line(String name, String id) {
        String stem = name.replaceAll("(?i)\\b(Talisman|Ring|Artifact|Relic|Heirloom)\\b", "").replaceAll("[^A-Za-z ]", "").trim().toLowerCase();
        return id.matches(".*_(TIER_)?\\d+") ? id.replaceAll("_(TIER_)?\\d+$", "").toLowerCase() : stem.isEmpty() ? id : stem;
    }

    /** Groups accessories where only the best one counts. */
    private static Collection<List<String>> families(Map<String, String> tiers) {
        Map<String, String> parent = new HashMap<>();
        for (String id : tiers.keySet()) parent.put(id, id);
        Map<String, String> first = new HashMap<>();
        for (String id : tiers.keySet()) {
            String other = first.putIfAbsent(line(Market.name(id), id), id);
            if (other != null) join(parent, id, other);
        }
        for (Recipe r : Recipe.all()) if (tiers.containsKey(r.output()))
            for (String part : r.ingredients().keySet()) if (tiers.containsKey(part)) join(parent, r.output(), part);
        Market.accessoryUpgrades().forEach((id, better) -> {
            for (String up : better) if (tiers.containsKey(id) && tiers.containsKey(up)) join(parent, id, up);
        });
        for (String[] l : LINES) for (String id : l) if (tiers.containsKey(id) && tiers.containsKey(l[0])) join(parent, id, l[0]);
        Map<String, List<String>> out = new TreeMap<>();
        for (String id : new TreeSet<>(tiers.keySet())) out.computeIfAbsent(root(parent, id), k -> new ArrayList<>()).add(id);
        return out.values();
    }

    private static String root(Map<String, String> p, String id) {
        while (!p.get(id).equals(id)) id = p.get(id);
        return id;
    }

    private static void join(Map<String, String> p, String a, String b) { p.put(root(p, a), root(p, b)); }

    private static void compute() {
        computed = System.currentTimeMillis();
        Map<String, String> tiers = Market.accessoryTiers();
        var owned = Config.INSTANCE.accessoryRarity;
        double recomb = Market.buy(RECOMB);
        List<Option> out = new ArrayList<>();
        total = 0;
        hidden = 0;
        var progress = Config.INSTANCE.progress;
        boolean full = progress.bagSize > 0 && progress.bagUsed >= progress.bagSize;
        for (List<String> family : families(tiers)) {
            int now = 0;
            String best = null;
            for (String id : family) if (owned.containsKey(id) && (best == null || power(owned.get(id)) > now)) { best = id; now = power(owned.get(id)); }
            total += now;
            // the bag lists every line once, so a line that's neither owned nor missing is on a page that hasn't been opened
            if (best == null && family.stream().noneMatch(id -> progress.missingAccessories.contains(Market.name(id)))) continue;
            boolean fresh = best == null;
            List<Option> mine = new ArrayList<>();
            if (best != null) {
                int base = TIERS.indexOf(tiers.get(best)), next = power(owned.get(best) + 1);
                if (recomb > 0 && base >= 0 && owned.get(best) <= base && next > now && !Config.INSTANCE.owned.contains("recomb:" + best)) mine.add(new Option(best, "Recomb " + Market.name(best), next - now, recomb, false));
            }
            // only the next step up, or only the best one that can be bought
            int goal = -1;
            for (String id : family) {
                int tier = TIERS.indexOf(tiers.get(id));
                if (owned.containsKey(id) || tier < 0 || power(tier) <= now || RecipeModule.cheapest(id) <= 0) continue;
                goal = goal < 0 ? tier : Config.INSTANCE.accessoryHighest ? Math.max(goal, tier) : Math.min(goal, tier);
            }
            // going for the best one, a recombobulator on the current one would be wasted
            if (goal >= 0 && Config.INSTANCE.accessoryHighest) mine.clear();
            for (String id : family) {
                int tier = TIERS.indexOf(tiers.get(id));
                if (owned.containsKey(id) || tier != goal || goal < 0) continue;
                double cost = RecipeModule.cheapest(id);
                if (cost <= 0) continue;
                if (power(tier) > now) mine.add(new Option(id, Market.name(id), power(tier) - now, cost, fresh));
                if (recomb > 0 && power(tier + 1) > now) mine.add(new Option(id, Market.name(id) + " + recomb", power(tier + 1) - now, cost + recomb, fresh));
            }
            // one suggestion per line, so they can all be bought together
            Comparator<Option> order = order();
            Option pick = mine.stream().min(order).orElse(null);
            if (pick == null) continue;
            if (pick.fresh() && full && !Config.INSTANCE.accessoryShowNew) hidden++;
            else out.add(pick);
        }
        out.sort(order());
        options = List.copyOf(out);
    }

    private static Comparator<Option> order() {
        return Config.INSTANCE.accessoryByPrice ? Comparator.comparingDouble(Option::cost) : Comparator.comparingDouble(Option::each);
    }

    private static int pageCount() { return Math.max(1, (options.size() + PER_PAGE - 1) / PER_PAGE); }

    @Override
    public boolean panelScroll(int steps) {
        page = Math.clamp(page + steps, 0, pageCount() - 1);
        return true;
    }

    @Override
    public List<Panel.Spec> panels(Containers.View v) {
        if (!v.title().contains("Accessory Bag")) return List.of();
        if (System.currentTimeMillis() - computed > 3000) compute();
        Config c = Config.INSTANCE;
        List<Tracker.Row> rows = new ArrayList<>();
        rows.add(Tracker.Row.value("Sort by", c.accessoryByPrice ? "LOWEST PRICE >" : "COINS PER POWER >", Ui.GREEN)
                .onClick(() -> { c.accessoryByPrice = !c.accessoryByPrice; computed = 0; }));
        rows.add(Tracker.Row.value("Show", c.accessoryHighest ? "HIGHEST TIER >" : "NEXT TIER >", Ui.GREEN)
                .onClick(() -> { c.accessoryHighest = !c.accessoryHighest; computed = 0; page = 0; }));
        rows.add(Tracker.Row.section(c.accessoryHighest ? "HIGHEST TIER" : "NEXT TIER", "POWER", "COST"));
        page = Math.clamp(page, 0, pageCount() - 1);
        for (Option o : options.subList(page * PER_PAGE, Math.min(options.size(), (page + 1) * PER_PAGE))) rows.add(Tracker.Row.stat(o.label(), "+" + o.gain(), Fmt.num(o.cost()), Ui.GOLD).onClick(() -> {
            Commands.leave(o.label().startsWith("Recomb ") ? "bz Recombobulator 3000" : "ahs " + Market.name(o.id()));
        }));
        if (pageCount() > 1) rows.add(Tracker.Row.value("Page " + (page + 1) + " of " + pageCount(), "SCROLL OR CLICK >", Ui.BLUE)
                .onClick(() -> page = (page + 1) % pageCount()));
        if (options.isEmpty()) rows.add(Tracker.Row.tip(Market.accessoryTiers().isEmpty() ? "Loading item list..." : "Nothing to suggest from the pages opened so far"));
        if (hidden > 0 || c.accessoryShowNew) rows.add(Tracker.Row.value(c.accessoryShowNew ? "New ones (need a slot)" : hidden + " new ones need a slot",
                c.accessoryShowNew ? "SHOWN >" : "HIDDEN >", Ui.DIM).onClick(() -> { c.accessoryShowNew = !c.accessoryShowNew; computed = 0; }));
        int seen = c.seenPages.getOrDefault("Accessory Bag", Set.of()).size(), all = c.pageCounts.getOrDefault("Accessory Bag", 1);
        if (seen < all) rows.add(Tracker.Row.tip("Seen " + seen + " of " + all + " pages. Open the rest to see every upgrade."));
        return List.of(new Panel.Spec("CHEAPEST POWER", total + " now", Ui.BLUE, rows));
    }
}
