package dev.everythingsb.features.calc;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Corpse profit and "is this mineshaft worth it" calculators. */
public class CalculatorModule implements Module {
    private record Loot(int amount, String item, int weight) {}

    private enum Corpse {
        LAPIS("Lapis", "LAPIS", 4.5, null),
        TUNGSTEN("Tungsten", "TUNGSTEN", 5.5, "TUNGSTEN_KEY"),
        UMBER("Umber", "TUNGSTEN", 5.5, "UMBER_KEY"),
        VANGUARD("Vanguard", "VANGUARD", 6.5, "SKELETON_KEY");

        final String label, table, key;
        final double rolls;
        Corpse(String label, String table, double rolls, String key) {
            this.label = label; this.table = table; this.rolls = rolls; this.key = key;
        }
    }

    private static final double[] EXTRA = {0, 10, 20, 30, 40.2};
    private static final int[] SECONDS = {30, 45, 60, 90, 120, 180};
    private static final int[] ENTRY = {0, 15, 30, 60, 120};
    private static final double[] TARGETS = {0, 5e6, 10e6, 15e6, 20e6, 30e6, 50e6, 75e6};

    private final Map<String, List<Loot>> tables = new HashMap<>();
    /** What mining has earned an hour this session. */
    private final java.util.function.DoubleSupplier mining;
    private int ticks;
    private boolean detected;

    public CalculatorModule(java.util.function.DoubleSupplier mining) { this.mining = mining; }

    @Override public String id() { return "calc"; }
    @Override public String name() { return "Calculators"; }
    @Override public boolean canDisable() { return false; }

    @Override
    public void init() {
        try (var in = new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(getClass().getResourceAsStream("/corpses.txt")), StandardCharsets.UTF_8))) {
            in.lines().filter(l -> !l.isBlank() && !l.startsWith("#")).forEach(l -> {
                String[] p = l.split(" ");
                tables.computeIfAbsent(p[0], k -> new ArrayList<>())
                        .add(new Loot(Integer.parseInt(p[1]), p[2], Integer.parseInt(p[3])));
            });
        } catch (Exception e) {
            System.err.println("[everythingsb] corpse tables: " + e);
        }
    }

    /** Only look prices up while one of these tabs is open. */
    @Override
    public Collection<String> priceIds() {
        if (!(Minecraft.getInstance().gui.screen() instanceof MenuScreen menu)
                || !(menu.page().equals("Corpses") || menu.page().equals("Mineshaft"))) return List.of();
        Set<String> ids = new LinkedHashSet<>(List.of("TUNGSTEN_KEY", "UMBER_KEY", "SKELETON_KEY"));
        tables.values().forEach(t -> t.forEach(l -> ids.add(l.item())));
        return ids;
    }

    /** Reads the "Frozen Corpses" tab list widget, if it's turned on. */
    @Override
    public void tick(Minecraft mc) {
        if (++ticks % 40 != 0 || mc.getConnection() == null) return;
        List<PlayerInfo> players = new ArrayList<>(mc.getConnection().getListedOnlinePlayers());
        players.sort(Comparator.comparing((PlayerInfo p) -> p.getTeam() == null ? "" : p.getTeam().getName())
                .thenComparing(p -> p.getProfile().name()));
        boolean inWidget = false;
        int[] found = new int[4];
        boolean any = false;
        for (PlayerInfo p : players) {
            if (p.getTabListDisplayName() == null) continue;
            String line = p.getTabListDisplayName().getString().replaceAll("§.", "").trim();
            if (line.startsWith("Frozen Corpses")) { inWidget = true; continue; }
            if (line.isEmpty()) inWidget = false;
            if (!inWidget) continue;
            for (Corpse c : Corpse.values()) {
                if (!line.startsWith(c.label + ":")) continue;
                any = true;
                if (line.toUpperCase().contains("NOT LOOTED")) found[c.ordinal()]++;
            }
        }
        if (any) Config.INSTANCE.corpses = found;
        detected = any;
    }

    private static double price(String item, Config.PriceMode mode) { return Prices.get(item, mode); }

    private static Config.PriceMode sellMode() {
        var mode = Config.INSTANCE.priceMode;
        return mode == Config.PriceMode.NPC ? Config.PriceMode.INSTA_SELL : mode;
    }

    private double loot(Corpse c) {
        var table = tables.getOrDefault(c.table, List.of());
        double weight = table.stream().mapToInt(Loot::weight).sum(), total = 0;
        for (Loot l : table) total += l.weight() / weight * l.amount() * Math.max(0, price(l.item(), sellMode()));
        return total * c.rolls * (1 + Config.INSTANCE.corpseExtra / 100);
    }

    /** Instant-buy price of the key, 0 if none is needed, -1 if not loaded. */
    private double keyCost(Corpse c) { return c.key == null ? 0 : price(c.key, Config.PriceMode.SELL_OFFER); }

    private double profit(Corpse c) { return loot(c) - Math.max(0, keyCost(c)); }

    private long unpriced() {
        return tables.values().stream().flatMap(List::stream).map(Loot::item).distinct()
                .filter(i -> price(i, sellMode()) < 0).count();
    }

    private static <T> T next(List<T> values, T current) { return values.get((values.indexOf(current) + 1) % values.size()); }

    private void priceNote(Ui ui) {
        long missing = unpriced();
        if (missing > 0) ui.note(missing + " loot items have no price yet. Prices load about one a second while this tab "
                + "is open; items that can't be sold stay at 0.");
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Corpses", this::corpsePage), new Page("Mineshaft", this::shaftPage));
    }

    private void corpsePage(Ui ui) {
        var c = Config.INSTANCE;
        CorpseLoot.lifetime(ui);
        ui.header("Average profit per corpse");
        ui.button("Extra item chance", c.corpseExtra + "%", () -> {
            int at = 0;
            for (int i = 0; i < EXTRA.length; i++) if (EXTRA[i] == c.corpseExtra) at = i;
            c.corpseExtra = EXTRA[(at + 1) % EXTRA.length];
        });
        for (Corpse type : Corpse.values()) {
            double cost = keyCost(type);
            String body = "Loot " + Fmt.num(loot(type)) + (type.key == null ? ", no key needed"
                    : cost < 0 ? ", key price loading" : ", key " + Fmt.num(cost));
            ui.card(type.label, cost < 0 ? "..." : Fmt.num(profit(type)), body,
                    profit(type) >= 0 ? Ui.GREEN : 0xFFFC8181, -1);
        }
        priceNote(ui);
        ui.note("These are long-run averages. Most of the value comes from rare rolls, so one corpse is often far lower. "
                + "Extra item chance comes from Gifts from the Departed and corpse milestones.");
    }

    private void shaftPage(Ui ui) {
        var c = Config.INSTANCE;
        ui.header("Corpses in this shaft");
        if (detected) ui.note("Filled in from your Frozen Corpses tab widget.");
        double total = 0, powder = 0;
        int looted = 0;
        List<String> skip = new ArrayList<>();
        for (Corpse type : Corpse.values()) {
            int n = c.corpses[type.ordinal()];
            ui.button(type.label + " corpses", String.valueOf(n), () -> c.corpses[type.ordinal()] = (n + 1) % 5);
            if (n == 0) continue;
            if (keyCost(type) >= 0 && profit(type) < 0) { skip.add(type.label); continue; }
            total += n * profit(type);
            looted += n;
            powder += n * (type == Corpse.LAPIS ? 1500 : type == Corpse.VANGUARD ? 37500 : 7500);
        }
        ui.header("Your time");
        ui.button("Seconds per corpse", c.secondsPerCorpse + "s",
                () -> c.secondsPerCorpse = next(Arrays.stream(SECONDS).boxed().toList(), c.secondsPerCorpse));
        ui.button("Getting into the shaft", c.entrySeconds + "s",
                () -> c.entrySeconds = next(Arrays.stream(ENTRY).boxed().toList(), c.entrySeconds));
        ui.button("Compare with", c.targetCoins == 0 ? "my mining tracker" : Fmt.num(c.targetCoins) + "/h",
                () -> c.targetCoins = next(Arrays.stream(TARGETS).boxed().toList(), c.targetCoins));

        double target = c.targetCoins == 0 ? mining.getAsDouble() : c.targetCoins;
        double seconds = c.entrySeconds + looted * c.secondsPerCorpse;
        double rate = looted == 0 ? 0 : total / seconds * 3600;
        String verdict, why;
        int colour;
        if (looted == 0) {
            verdict = "SKIP"; colour = 0xFFFC8181;
            why = skip.isEmpty() ? "Set the corpse counts above." : "No corpse here covers its key.";
        } else if (target <= 0) {
            verdict = "?"; colour = Ui.GOLD;
            why = "Run the mining tracker for a while, or pick a coins per hour to compare with.";
        } else if (rate >= target) {
            verdict = "WORTH IT"; colour = Ui.GREEN;
            why = Fmt.num(rate) + "/h here beats " + Fmt.num(target) + "/h.";
        } else {
            verdict = "SKIP"; colour = 0xFFFC8181;
            why = Fmt.num(rate) + "/h here is less than " + Fmt.num(target) + "/h.";
        }
        ui.card("Verdict", verdict, why, colour, -1);
        ui.card("Expected coins", Fmt.num(total), looted + " corpses worth looting, about " + (int) seconds + " seconds"
                + (skip.isEmpty() ? "" : ". Skip " + String.join(" and ", skip) + " (key costs more than the loot)"),
                Ui.ACCENT, -1);
        ui.header("Glacite Golem (level 100)");
        ui.note("+" + looted + " Pristine after looting these, +100 Mining Fortune inside mineshafts, "
                + "+20% Glacite Powder.");
        ui.note("Corpse powder with the golem: about " + Fmt.num(powder * 1.2 + looted * 250)
                + " including the 250 per corpse leaving bonus. Powder and the Pristine boost are not counted in coins.");
        priceNote(ui);
    }
}
