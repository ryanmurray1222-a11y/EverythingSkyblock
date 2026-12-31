package dev.tidekit.features.minions;

import dev.tidekit.util.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Tier XI minion coins per day, with price spikes capped against the past week's median. */
final class Minions {
    record Drop(String id, double perHarvest, String packed, int packSize, double npc) {}
    record Minion(String name, double seconds, Drop... drops) {}
    record Fuel(String name, String id, double speed, double multiplier, double usedPerDay) {}
    record Upgrade(String name, double speed, boolean diamonds) {}

    private static final Drop DIAMOND = new Drop("DIAMOND", 0.1, "ENCHANTED_DIAMOND", 160, 8);
    private static final List<Minion> MINIONS = List.of(
        new Minion("Snow XI", 6.5, new Drop("SNOW_BALL", 4, "ENCHANTED_SNOW_BLOCK", 640, 1)),
        new Minion("Clay XI", 16, new Drop("CLAY_BALL", 4, "ENCHANTED_CLAY_BALL", 160, 3)),
        new Minion("Slime XI", 12, new Drop("SLIME_BALL", 2, "ENCHANTED_SLIME_BALL", 160, 5)),
        new Minion("Tarantula XI", 10,
            new Drop("STRING", 3.16, "ENCHANTED_STRING", 160, 3),
            new Drop("SPIDER_EYE", 1, "ENCHANTED_SPIDER_EYE", 160, 3),
            new Drop("IRON_INGOT", 0.2, "ENCHANTED_IRON", 160, 3)),
        new Minion("Revenant XI", 10,
            new Drop("ROTTEN_FLESH", 3.16, "ENCHANTED_ROTTEN_FLESH", 160, 2),
            new Drop("DIAMOND", 0.2, "ENCHANTED_DIAMOND", 160, 8)));
    private static final List<Fuel> FUELS = List.of(
        new Fuel("no fuel", null, 0, 1, 0),
        new Fuel("Enchanted Lava Bucket", null, 25, 1, 0),
        new Fuel("Plasma Bucket", null, 35, 1, 0),
        new Fuel("Foul Flesh", "FOUL_FLESH", 90, 1, 4.8),
        new Fuel("Catalyst", "CATALYST", 0, 3, 8),
        new Fuel("Hyper Catalyst", "HYPER_CATALYST", 0, 4, 4));
    private static final List<Upgrade> UPGRADES = List.of(
        new Upgrade("Flycatcher", 20, false),
        new Upgrade("Minion Expander", 5, false),
        new Upgrade("Diamond Spreading", 0, true));

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static final Map<String, double[]> MEDIAN = new ConcurrentHashMap<>(); // {instant sell, sell offer, fetched at}
    private static volatile boolean busy;
    private static long next;

    static Set<String> ids() {
        Set<String> out = new LinkedHashSet<>();
        for (Minion m : MINIONS) for (Drop d : m.drops) { out.add(d.id); out.add(d.packed); }
        out.add(DIAMOND.id);
        out.add(DIAMOND.packed);
        for (Fuel f : FUELS) if (f.id != null) out.add(f.id);
        return out;
    }

    static void tick() {
        long now = System.currentTimeMillis();
        if (busy || now < next) return;
        for (String id : ids()) {
            double[] m = MEDIAN.get(id);
            if (m != null && now - m[2] < 3_600_000) continue;
            busy = true;
            next = now + 1500;
            HttpRequest req = HttpRequest.newBuilder(URI.create("https://sky.coflnet.com/api/bazaar/" + id + "/history/week"))
                    .header("User-Agent", "tidekit/2.0").timeout(Duration.ofSeconds(15)).build();
            HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString()).whenComplete((r, err) -> {
                double sell = 0, buy = 0;
                try {
                    if (err == null && r.statusCode() == 200) {
                        List<Double> sells = new ArrayList<>(), buys = new ArrayList<>();
                        for (JsonElement el : JsonParser.parseString(r.body()).getAsJsonArray()) {
                            var o = el.getAsJsonObject();
                            if (o.has("sell")) sells.add(o.get("sell").getAsDouble());
                            if (o.has("buy")) buys.add(o.get("buy").getAsDouble());
                        }
                        sell = median(sells);
                        buy = median(buys);
                    }
                } catch (Exception e) {
                    System.err.println("[fishprofit] history " + id + ": " + e);
                }
                // failures retry after about five minutes
                long at = sell > 0 || buy > 0 ? System.currentTimeMillis() : System.currentTimeMillis() - 3_300_000;
                MEDIAN.put(id, new double[] {sell, buy, at});
                busy = false;
            });
            return;
        }
    }

    private static double median(List<Double> list) {
        if (list.isEmpty()) return 0;
        Collections.sort(list);
        return list.get(list.size() / 2);
    }

    /** Current price, capped at 125% of the weekly median. 0 if not on the bazaar or unknown. */
    private static double fair(String id, Set<String> spikes) {
        var mode = Config.INSTANCE.priceMode;
        double now = Prices.get(id, mode);
        double[] m = MEDIAN.get(id);
        double med = m == null ? 0 : m[mode == Config.PriceMode.SELL_OFFER ? 1 : 0];
        if (now <= 0 || med <= 0) return 0; // no history means we can't trust the price
        if (now > med * 1.25) { spikes.add(id); return med * 1.25; }
        return now;
    }

    private static double unit(Drop d, Set<String> spikes) {
        if (Config.INSTANCE.priceMode == Config.PriceMode.NPC) return d.npc;
        return Math.max(d.npc, Math.max(fair(d.id, spikes), fair(d.packed, spikes) / d.packSize));
    }

    static List<String> ranking() {
        record Row(double coins, String text) {}
        List<Row> rows = new ArrayList<>();
        for (Minion m : MINIONS) {
            Row best = null;
            for (Fuel f : FUELS) {
                double cost = 0;
                if (f.id != null) {
                    double price = Prices.get(f.id, Config.PriceMode.SELL_OFFER);
                    if (price <= 0) continue;
                    cost = price * f.usedPerDay;
                }
                // two upgrade slots: one is assumed to be a Super Compactor 3000
                for (Upgrade u : UPGRADES) {
                    Set<String> spikes = new TreeSet<>();
                    double harvests = 86_400 / (2 * m.seconds / (1 + (f.speed + u.speed) / 100)) * f.multiplier;
                    double coins = -cost;
                    for (Drop d : m.drops) coins += harvests * d.perHarvest * unit(d, spikes);
                    if (u.diamonds) coins += harvests * DIAMOND.perHarvest * unit(DIAMOND, spikes);
                    if (best == null || coins > best.coins)
                        best = new Row(coins, String.format("%s: %,.0f/day, %s + %s%s", m.name, coins, f.name, u.name,
                                spikes.isEmpty() ? "" : " (spike capped)"));
                }
            }
            if (best != null) rows.add(best);
        }
        rows.sort(Comparator.comparingDouble(Row::coins).reversed());
        List<String> out = new ArrayList<>();
        long loaded = ids().stream().filter(MEDIAN::containsKey).count();
        if (loaded < ids().size()) out.add("Loading prices " + loaded + "/" + ids().size() + ", numbers will change...");
        rows.forEach(r -> out.add(r.text));
        out.add("Per minion, tier XI, with Super Compactor 3000. Only these five are compared.");
        out.add("Setup cost, storage limits and hoppers are not included.");
        return out;
    }
}
