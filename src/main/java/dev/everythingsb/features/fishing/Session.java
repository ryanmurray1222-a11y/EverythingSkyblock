package dev.everythingsb.features.fishing;

import dev.everythingsb.util.*;

import com.google.gson.Gson;
import net.fabricmc.loader.api.FabricLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

final class Session {
    final Map<String, Long> drops = new LinkedHashMap<>();
    final Map<String, Double> baitUsed = new LinkedHashMap<>();
    double coins, skillXp;
    int kills;
    long activeMs;
    transient long lastActivity;
    boolean paused;

    void activity() { lastActivity = System.currentTimeMillis(); }

    boolean active() { return !paused && System.currentTimeMillis() - lastActivity < 90_000; }

    void add(String id, long n) { if (!paused && !Config.INSTANCE.hidden.contains("fishing:" + id)) { drops.merge(id, n, Long::sum); History.add(id, n); } }

    double hours() { return activeMs / 3_600_000.0; }

    double perHour(double v) { return activeMs < 30_000 ? 0 : v / hours(); }

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("fishprofit_session.json");

    static Session load() {
        try {
            if (Files.exists(FILE)) {
                Session s = new Gson().fromJson(Files.readString(FILE), Session.class);
                s.paused = false;
                return s;
            }
        } catch (Exception e) {
            System.err.println("[fishprofit] bad session file: " + e);
        }
        return new Session();
    }

    void save() {
        try { Files.writeString(FILE, new Gson().toJson(this)); }
        catch (Exception e) { System.err.println("[fishprofit] session save failed: " + e); }
    }

    /** Coins spent on bait, at the current instant-buy price. */
    static double baitCost(Map<String, Double> used) {
        double total = 0;
        for (var e : used.entrySet()) total += Math.max(0, Prices.get(e.getKey(), Config.PriceMode.SELL_OFFER)) * e.getValue();
        return total;
    }

    double value(Config.PriceMode mode) {
        double total = coins;
        for (var e : drops.entrySet()) total += Math.max(0, Prices.get(e.getKey(), mode)) * e.getValue();
        return total;
    }

    long unpriced(Config.PriceMode mode) {
        return drops.keySet().stream().filter(id -> Prices.get(id, mode) < 0).count();
    }
}
