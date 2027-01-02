package dev.everythingsb.features.fishing;

import dev.everythingsb.util.*;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Saved drop rates per fishing spot (area + water or lava), valued at current prices. */
final class History {
    static class Spot {
        long ms;
        Map<String, Long> drops = new HashMap<>();
        Map<String, Double> bait = new HashMap<>();
    }

    static String spot = "Unknown (water)";
    private static Map<String, Spot> spots = new HashMap<>();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("fishprofit_history.json");

    private static Spot current() { return spots.computeIfAbsent(spot, k -> new Spot()); }

    static void time(long ms) { current().ms += ms; }

    static void add(String id, long n) { current().drops.merge(id, n, (a, b) -> a + b > 0 ? a + b : null); }

    static void bait(String id, double n) { current().bait.merge(id, n, (a, b) -> a + b > 0 ? a + b : null); }

    static Set<String> ids() {
        Set<String> out = new HashSet<>();
        spots.values().forEach(s -> { out.addAll(s.drops.keySet()); out.addAll(s.bait.keySet()); });
        return out;
    }

    /** Coins per hour at each spot with five minutes of data, best first. */
    static List<Rates.Spot> spots() {
        List<Rates.Spot> out = new ArrayList<>();
        spots.forEach((name, s) -> {
            if (s.ms < 300_000) return;
            double value = s.drops.entrySet().stream().mapToDouble(e -> Market.worth(e.getKey()) * e.getValue()).sum() - Session.baitCost(s.bait);
            out.add(new Rates.Spot(name, value / (s.ms / 3_600_000.0), s.ms));
        });
        out.sort(Comparator.comparingDouble(Rates.Spot::perHour).reversed());
        return out;
    }

    static List<String> ranking() {
        record Row(double rate, String text) {}
        var mode = Config.INSTANCE.priceMode;
        List<Row> rows = new ArrayList<>();
        spots.forEach((name, s) -> {
            if (s.ms < 60_000) return;
            double value = 0;
            int missing = 0;
            for (var e : s.drops.entrySet()) {
                double price = Prices.get(e.getKey(), mode);
                if (price < 0) missing++;
                else value += price * e.getValue();
            }
            double rate = (value - Session.baitCost(s.bait)) / (s.ms / 3_600_000.0);
            rows.add(new Row(rate, String.format("%s: %,.0f/h from %d min%s%s", name, rate, s.ms / 60_000,
                    s.ms < 1_800_000 ? " (short sample)" : "",
                    missing > 0 ? ", " + missing + " unpriced" : "")));
        });
        rows.sort(Comparator.comparingDouble(Row::rate).reversed());
        List<String> out = new ArrayList<>(rows.stream().limit(12).map(Row::text).toList());
        if (out.isEmpty()) out.add("Fish somewhere for at least a minute to see it here.");
        out.add("Item drops minus bait. Treasure coins are not included.");
        return out;
    }

    static void load() {
        try {
            if (Files.exists(FILE))
                spots = new Gson().fromJson(Files.readString(FILE), new TypeToken<HashMap<String, Spot>>() {}.getType());
        } catch (Exception e) {
            System.err.println("[fishprofit] bad history file: " + e);
        }
    }

    static void save() {
        try { Files.writeString(FILE, new Gson().toJson(spots)); }
        catch (Exception e) { System.err.println("[fishprofit] history save failed: " + e); }
    }
}
