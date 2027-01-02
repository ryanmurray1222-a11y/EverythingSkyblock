package dev.everythingsb.features.attributes;

import bazaarhelper.BazaarData;
import bazaarhelper.BazaarProduct;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Price of every attribute shard, how it changed over a day and a week, and a message when one you watch gets cheap. */
public class ShardPrices implements Module {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("everythingsb_shards.json");
    private static final long BLOCK = 4 * 3_600_000L;
    private static final int WEEK = 7 * 6, SHOWN = 60;
    private enum Order {
        CHEAP("Cheapest"), DEAR("Most expensive"), DROPS("Dropped most"), RISES("Rose most"), SOLD("Sells most");
        final String label;
        Order(String label) { this.label = label; }
    }
    private record Shard(String id, double buy, double sell, long perDay, Double day, Double week) {}

    /** Shard -> four hour block -> price to buy one. */
    private Map<String, TreeMap<Long, Double>> log = new HashMap<>();
    private List<Shard> shards = List.of();
    private final Map<String, Long> told = new HashMap<>();
    private Order order = Order.DROPS;
    private boolean watching, changed;
    private int ticks;

    @Override public String id() { return "shards"; }
    @Override public String name() { return "Attribute Price Tracker"; }

    @Override
    public void init() {
        try {
            if (Files.exists(FILE)) log = new Gson().fromJson(Files.readString(FILE), new TypeToken<HashMap<String, TreeMap<Long, Double>>>() {}.getType());
        } catch (Exception e) { System.err.println("[everythingsb] shard prices: " + e); }
        if (log == null) log = new HashMap<>();
    }

    @Override
    public void tick(Minecraft mc) {
        if (++ticks % 200 != 1 || BazaarData.latest().isEmpty()) return;
        long block = System.currentTimeMillis() / BLOCK;
        List<Shard> out = new ArrayList<>();
        for (BazaarProduct p : BazaarData.latest().values()) {
            if (!p.id().startsWith("SHARD_") || p.instantBuy() <= 0) continue;
            var prices = log.computeIfAbsent(p.id(), k -> new TreeMap<>());
            if (prices.putIfAbsent(block, p.instantBuy()) == null) changed = true;
            prices.headMap(block - WEEK).clear();
            out.add(new Shard(p.id(), p.instantBuy(), p.instantSell(), p.weeklyBought() / 7, since(prices, block - 6, p.instantBuy()), since(prices, block - WEEK, p.instantBuy())));
            if (Config.INSTANCE.watchedShards.contains(p.id())) watch(p, prices);
        }
        shards = out;
        if (changed && ticks % 6000 == 1) save();
    }

    /** Percent change since the oldest price from then on, or null while there's nothing old enough to compare with. */
    private static Double since(TreeMap<Long, Double> prices, long from, double now) {
        var then = prices.ceilingEntry(from);
        long block = System.currentTimeMillis() / BLOCK;
        // half of the time at least, or "a week" would really be yesterday
        if (then == null || block - then.getKey() < Math.max(1, (block - from) / 2)) return null;
        return (now / then.getValue() - 1) * 100;
    }

    private void watch(BazaarProduct p, TreeMap<Long, Double> prices) {
        if (prices.size() < 6) return;
        double usual = prices.values().stream().mapToDouble(d -> d).sorted().skip(prices.size() / 2).findFirst().orElse(0);
        long now = System.currentTimeMillis();
        if (p.instantBuy() > usual * 0.85 || now - told.getOrDefault(p.id(), 0L) < 3 * 3_600_000L) return;
        told.put(p.id(), now);
        Commands.say("§d" + Fmt.title(p.id()) + " §7is cheap: §6" + Fmt.num(p.instantBuy()) + " §7instead of the usual §6" + Fmt.num(usual));
    }

    private void save() {
        changed = false;
        try { Files.writeString(FILE, new Gson().toJson(log)); }
        catch (Exception e) { System.err.println("[everythingsb] shard prices save: " + e); }
    }

    @Override public void shutdown() { if (changed) save(); }

    private static String change(Double c) { return c == null ? "§8--" : (c > 0.5 ? "§c+" : c < -0.5 ? "§a" : "§7") + Math.round(c) + "%"; }

    private List<Shard> sorted() {
        Comparator<Shard> by = switch (order) {
            case CHEAP -> Comparator.comparingDouble(Shard::buy);
            case DEAR -> Comparator.comparingDouble(Shard::buy).reversed();
            case DROPS -> Comparator.comparingDouble(s -> s.day() == null ? 0 : s.day());
            case RISES -> Comparator.comparingDouble(s -> s.day() == null ? 0 : -s.day());
            case SOLD -> Comparator.comparingLong(Shard::perDay).reversed();
        };
        // an offer nobody takes says nothing about the price
        return shards.stream().filter(s -> order == Order.SOLD || s.perDay() >= 2).sorted(by).limit(SHOWN).toList();
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Shard Prices", ui -> {
            Config c = Config.INSTANCE;
            ui.header("Attribute shards on the bazaar");
            List<Ui.Chip> chips = new ArrayList<>();
            for (Order o : Order.values()) chips.add(new Ui.Chip(o.label, o == order, () -> order = o));
            ui.chips(chips);
            ui.button("Clicking a shard", watching ? "WATCHES IT" : "OPENS THE BAZAAR", () -> watching = !watching);
            if (shards.isEmpty()) { ui.note("Waiting for bazaar prices."); return; }
            List<Shard> watched = shards.stream().filter(s -> c.watchedShards.contains(s.id())).sorted(Comparator.comparing(Shard::id)).toList();
            if (!watched.isEmpty()) {
                ui.header("Watching");
                watched.forEach(s -> row(ui, s));
            }
            ui.header("Price, past day, past week");
            sorted().forEach(s -> row(ui, s));
            ui.note("Prices are what one costs right now. The mod notes them every four hours while you play, so changes appear after the first day."
                    + " Watched shards get a message in chat when they're 15% below their usual price.");
        }));
    }

    private void row(Ui ui, Shard s) {
        Config c = Config.INSTANCE;
        boolean on = c.watchedShards.contains(s.id());
        ui.link((on ? "§6* §r" : "") + Fmt.title(s.id()), "§6" + Fmt.num(s.buy()) + "  " + change(s.day()) + "  " + change(s.week()), Ui.GOLD, () -> {
            if (!watching) { Minecraft.getInstance().gui.setScreen(null); Commands.find(s.id()); return; }
            if (!c.watchedShards.remove(s.id())) c.watchedShards.add(s.id());
            c.save();
        });
    }
}
