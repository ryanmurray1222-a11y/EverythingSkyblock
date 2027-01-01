package dev.everythingsb.util;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** What you gathered in each place and how long it took, so old sessions can be valued at today's prices. */
public final class Rates {
    public static final class Rate {
        public long ms;
        public Map<String, Double> items = new HashMap<>();
        public double value() { return items.entrySet().stream().mapToDouble(e -> Market.worth(e.getKey()) * e.getValue()).sum(); }
        public double perHour() { return ms <= 0 ? 0 : value() / (ms / 3_600_000.0); }
    }
    public record Spot(String name, double perHour, long ms) {}

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("everythingsb_rates.json");
    private static Map<String, Map<String, Rate>> all = load();

    private static Map<String, Map<String, Rate>> load() {
        try {
            if (Files.exists(FILE)) return new Gson().fromJson(Files.readString(FILE), new TypeToken<HashMap<String, HashMap<String, Rate>>>() {}.getType());
        } catch (Exception e) { System.err.println("[everythingsb] rates file: " + e); }
        return new HashMap<>();
    }

    public static void save() {
        try { Files.writeString(FILE, new Gson().toJson(all)); }
        catch (Exception e) { System.err.println("[everythingsb] rates save: " + e); }
    }

    /** Forgets every recorded rate for one activity. */
    public static void forget(String activity) { all.put(activity, new HashMap<>()); save(); }

    public static boolean has(String activity) { return all.containsKey(activity); }
    public static Rate at(String activity, String spot) {
        return all.computeIfAbsent(activity, k -> new HashMap<>()).computeIfAbsent(spot, k -> new Rate());
    }

    /** Best first. Places with under five minutes are left out. */
    public static List<Spot> ranking(String activity) {
        return all.getOrDefault(activity, Map.of()).entrySet().stream().filter(e -> e.getValue().ms >= 300_000)
                .map(e -> new Spot(e.getKey(), e.getValue().perHour(), e.getValue().ms))
                .sorted(Comparator.comparingDouble(Spot::perHour).reversed()).toList();
    }
}
