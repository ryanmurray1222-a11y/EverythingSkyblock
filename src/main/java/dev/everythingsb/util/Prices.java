package dev.everythingsb.util;

import bazaarhelper.BazaarData;
import bazaarhelper.BazaarProduct;

/** Prices for the trackers: bazaar, or the cheapest BIN, or what an NPC pays. All from Hypixel's public API. */
public final class Prices {
    /** Returns -1 while a price is unknown. */
    public static double get(String id, Config.PriceMode mode) {
        if (mode == Config.PriceMode.NPC) return npc(id);
        BazaarProduct p = BazaarData.product(id);
        double v = p == null ? Market.buy(id) : mode == Config.PriceMode.INSTA_SELL ? p.instantSell() : p.instantBuy();
        return v > 0 ? v : npc(id);
    }

    private static double npc(String id) {
        double listed = Market.npcPrice(id);
        return listed > 0 ? listed : Items.NPC.getOrDefault(id, -1.0);
    }
}
