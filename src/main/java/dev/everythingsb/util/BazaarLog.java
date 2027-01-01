package dev.everythingsb.util;

import bazaarhelper.BazaarData;
import bazaarhelper.BazaarProduct;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** One bazaar price an hour for a few items, kept for a week, so a sudden spike doesn't look normal. */
public final class BazaarLog {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("everythingsb_bazaar.json");
    private static final long HOUR = 3_600_000;
    /** Item -> hour -> sell price, buy price. */
    private static Map<String, TreeMap<Long, double[]>> log = load();

    private static Map<String, TreeMap<Long, double[]>> load() {
        try {
            if (Files.exists(FILE)) return new Gson().fromJson(Files.readString(FILE), new TypeToken<HashMap<String, TreeMap<Long, double[]>>>() {}.getType());
        } catch (Exception e) { System.err.println("[everythingsb] bazaar log: " + e); }
        return new HashMap<>();
    }

    /** Notes the price now, then gives the middle sell and buy price of the last week. Null if it was never on the bazaar. */
    public static double[] median(String id) {
        BazaarProduct p = BazaarData.product(id);
        var prices = log.computeIfAbsent(id, k -> new TreeMap<>());
        long hour = System.currentTimeMillis() / HOUR;
        if (p != null && p.instantSell() > 0) prices.putIfAbsent(hour, new double[] {p.instantSell(), p.instantBuy()});
        prices.headMap(hour - 168).clear();
        if (prices.isEmpty()) return null;
        return new double[] {middle(prices, 0), middle(prices, 1), 0};
    }

    private static double middle(TreeMap<Long, double[]> prices, int which) {
        double[] sorted = prices.values().stream().mapToDouble(p -> p[which]).sorted().toArray();
        return sorted[(sorted.length - 1) / 2];
    }

    public static void save() {
        try { Files.writeString(FILE, new Gson().toJson(log)); }
        catch (Exception e) { System.err.println("[everythingsb] bazaar log save: " + e); }
    }
}
