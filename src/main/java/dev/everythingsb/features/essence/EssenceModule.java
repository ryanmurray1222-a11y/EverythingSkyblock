package dev.everythingsb.features.essence;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.minecraft.world.item.ItemStack;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What it costs to max each essence shop, beside the shop and on the Essence tab. */
public class EssenceModule implements Module {
    private record Perk(String shop, String name, int[] costs) {
        String key() { return shop + ":" + name; }
        int level() { return Math.min(costs.length, Config.INSTANCE.progress.essence.getOrDefault(key(), 0)); }
        int left() { return Arrays.stream(costs, level(), costs.length).sum(); }
    }
    public record Next(String label, int essence, String type, double cost) {}

    private static final Map<String, List<Perk>> SHOPS = new LinkedHashMap<>();
    private static final Pattern NAME = Pattern.compile("^(.*?)(?: ([IVX]+|(?i:common|uncommon|rare|epic|legendary)))?$");
    private static final List<String> RARITIES = List.of("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY");
    private static final Pattern HAVE = Pattern.compile("Your ([A-Za-z ]+) Essence: ([\\d,]+)");
    /** Perks in the game that the price list doesn't have yet. */
    private final Set<String> unknown = new TreeSet<>();
    private String open;
    private int ticks;

    @Override public String id() { return "essence"; }
    @Override public String name() { return "Essence Shop Costs"; }

    @Override
    public void init() {
        try (var in = new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(getClass().getResourceAsStream("/essence_shops.txt")), StandardCharsets.UTF_8))) {
            in.lines().filter(l -> !l.isBlank() && !l.startsWith("#")).forEach(l -> {
                String[] p = l.split("\\|");
                SHOPS.computeIfAbsent(p[0], k -> new ArrayList<>())
                        .add(new Perk(p[0], p[1], Arrays.stream(p[2].split(",")).mapToInt(Integer::parseInt).toArray()));
            });
        } catch (Exception e) {
            System.err.println("[everythingsb] essence_shops.txt: " + e);
        }
    }

    private static String shop(String title) {
        if (!title.contains("Essence") || title.contains("Guide")) return null;
        for (String s : SHOPS.keySet()) if (title.toUpperCase().contains(s + " ESSENCE")) return s;
        return null;
    }

    private static String plain(String s) { return s.toLowerCase().replaceAll("[^a-z]", ""); }

    @Override
    public void menuTick(Containers.View v) {
        if (++ticks % 5 != 0) return;
        open = shop(v.title());
        if (open == null) return;
        var progress = Config.INSTANCE.progress;
        for (var slot : v.slots()) {
            ItemStack s = slot.getItem();
            if (s.isEmpty()) continue;
            List<String> lore = Stacks.lore(s);
            for (String l : lore) {
                Matcher h = HAVE.matcher(l);
                if (h.find()) progress.essenceHave.put(open, (int) Pet.number(h.group(2)));
            }
            Matcher m = NAME.matcher(Stacks.name(s));
            if (!m.matches()) continue;
            boolean known = false;
            for (Perk p : SHOPS.get(open)) {
                // "Drake Piper" has no level in its name; "Boss Luck III" does
                if (!plain(p.name()).equals(plain(m.group(1))) && !plain(p.name()).equals(plain(Stacks.name(s)))) continue;
                int shown = m.group(2) == null ? 1 : RARITIES.contains(m.group(2).toUpperCase())
                        ? RARITIES.indexOf(m.group(2).toUpperCase()) + 1 : Stacks.level(m.group(2));
                known = true;
                // a perk you can still buy shows its next level
                progress.essence.put(p.key(), lore.contains("UNLOCKED") ? shown : shown - 1);
            }
            if (!known && (lore.contains("UNLOCKED") || lore.contains("Click to unlock!"))) unknown.add(open + ":" + m.group(1));
        }
        progress.essence.put(open + ":", 1);
    }

    private static boolean seen(String shop) { return Config.INSTANCE.progress.essence.containsKey(shop + ":"); }

    private static double price(String shop) { return Market.buy("ESSENCE_" + shop); }

    private static int left(String shop) { return SHOPS.get(shop).stream().mapToInt(Perk::left).sum(); }

    /** Essence still to buy after using what you have. */
    private static int toBuy(String shop) { return Math.max(0, left(shop) - Config.INSTANCE.progress.essenceHave.getOrDefault(shop, 0)); }

    private static String coins(String shop, int essence) {
        double p = price(shop);
        return essence == 0 ? "0" : p <= 0 ? "no price" : Fmt.num(p * essence);
    }

    /** Cheapest next levels in shops you've opened. */
    public static List<Next> next(int n) {
        List<Next> out = new ArrayList<>();
        SHOPS.forEach((shop, perks) -> {
            if (seen(shop) && price(shop) > 0) for (Perk p : perks) if (p.level() < p.costs().length)
                out.add(new Next(p.name() + " " + (p.level() + 1), p.costs()[p.level()], Market.title(shop), price(shop) * p.costs()[p.level()]));
        });
        out.sort(Comparator.comparingDouble(Next::cost));
        return out.subList(0, Math.min(n, out.size()));
    }

    @Override
    public List<Panel.Spec> panels(Containers.View v) {
        String shop = shop(v.title());
        if (shop == null) return List.of();
        List<Tracker.Row> rows = new ArrayList<>();
        rows.add(Tracker.Row.section("TO MAX", "ESSENCE", "COINS"));
        SHOPS.get(shop).stream().filter(p -> p.left() > 0).sorted(Comparator.comparingInt(Perk::left)).forEach(p -> rows.add(Tracker.Row.stat(
                p.name() + " " + p.level() + "/" + p.costs().length, String.format("%,d", p.left()), coins(shop, p.left()), Ui.GOLD)));
        int left = left(shop), have = Config.INSTANCE.progress.essenceHave.getOrDefault(shop, 0);
        rows.add(Tracker.Row.line());
        if (left == 0) rows.add(Tracker.Row.value("Every perk", "MAXED", Ui.GREEN));
        else {
            rows.add(Tracker.Row.stat("Total", String.format("%,d", left), coins(shop, left), Ui.WHITE));
            if (have > 0) rows.add(Tracker.Row.stat("After what you have", String.format("%,d", toBuy(shop)), coins(shop, toBuy(shop)), Ui.GREEN));
            if (price(shop) <= 0) rows.add(Tracker.Row.tip("This essence isn't sold on the bazaar"));
            rows.add(Tracker.Row.tip("Perks only. Items you can trade for aren't counted."));
        }
        for (String u : unknown) if (u.startsWith(shop + ":")) rows.add(Tracker.Row.tip("Not counted, price list doesn't have it: " + u.substring(shop.length() + 1)));
        return List.of(new Panel.Spec("MAX " + shop + " SHOP", "", Ui.PURPLE, rows));
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Essence", ui -> {
            ui.header("Cost to max every shop");
            double total = 0;
            for (String shop : SHOPS.keySet()) if (price(shop) > 0) total += price(shop) * toBuy(shop);
            ui.card("All shops", Fmt.num(total), "Instant buy prices, after the essence you already have.", Ui.GOLD, -1);
            for (String shop : SHOPS.keySet()) {
                int all = SHOPS.get(shop).stream().mapToInt(p -> Arrays.stream(p.costs()).sum()).sum(), left = left(shop);
                ui.card(Market.title(shop), left == 0 ? "MAXED" : coins(shop, toBuy(shop)),
                        left == 0 ? "Every perk is maxed." : String.format("%,d essence left, %,d to buy.", left, toBuy(shop))
                                + (seen(shop) ? "" : " Open this shop once to read your levels."),
                        left == 0 ? Ui.GREEN : seen(shop) ? Ui.PURPLE : Ui.DIM, 1 - left / (float) all);
            }
        }));
    }
}
