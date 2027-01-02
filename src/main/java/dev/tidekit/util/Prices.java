package dev.tidekit.util;

import dev.everythingsb.util.Market;

/** Prices from the shared bazaar and auction lists. */
public final class Prices {
    /** Returns -1 while a price is still unknown. */
    public static double get(String id, Config.PriceMode mode) {
        if (mode == Config.PriceMode.NPC) return Items.NPC.getOrDefault(id, -1.0);
        var p = bazaarhelper.BazaarData.product(id);
        double v = p == null ? Market.buy(id) : mode == Config.PriceMode.INSTA_SELL ? p.instantSell() : p.instantBuy();
        return v > 0 ? v : Items.NPC.getOrDefault(id, -1.0);
    }

    public static void tick(Iterable<String> wanted) {}
}
