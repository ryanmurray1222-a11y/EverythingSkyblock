package dev.everythingsb.features.fishing;

import dev.everythingsb.util.*;

import java.util.LinkedHashMap;
import java.util.Map;

/** One fishing session. Ends when you change lobby. */
final class Session {
    final Map<String, Long> drops = new LinkedHashMap<>();
    final Map<String, Double> baitUsed = new LinkedHashMap<>();
    /** Rare sea creatures by name. */
    final Map<String, Config.Rare> rares = new LinkedHashMap<>();
    double coins;
    int kills;
    long activeMs;
    transient long lastActivity;
    boolean paused;

    void activity() { lastActivity = System.currentTimeMillis(); }

    boolean active() { return !paused && System.currentTimeMillis() - lastActivity < 90_000; }

    void add(String id, long n) { if (!paused && !Config.INSTANCE.hidden.contains("fishing:" + id)) { drops.merge(id, n, Long::sum); History.add(id, n); } }

    double hours() { return activeMs / 3_600_000.0; }

    double perHour(double v) { return activeMs < 30_000 ? 0 : v / hours(); }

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
