package dev.everythingsb.util;


import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Live prices from SkyCofl (sky.coflnet.com). One request at a time, cached 5 minutes. */
public final class Prices {
    record Price(double instaSell, double sellOffer, long at) {}

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static final Map<String, Price> CACHE = new ConcurrentHashMap<>();
    private static volatile boolean busy;
    private static long nextRequest;

    /** Returns -1 while a price is still unknown. */
    public static double get(String id, Config.PriceMode mode) {
        if (mode == Config.PriceMode.NPC) return npc(id);
        Price p = CACHE.get(id);
        if (p == null) return -1;
        double v = mode == Config.PriceMode.INSTA_SELL ? p.instaSell : p.sellOffer;
        return v > 0 ? v : npc(id);
    }

    private static double npc(String id) {
        double listed = Market.npcPrice(id);
        return listed > 0 ? listed : Items.NPC.getOrDefault(id, -1.0);
    }

    public static void tick(Iterable<String> wanted) {
        long now = System.currentTimeMillis();
        if (busy || now < nextRequest) return;
        for (String id : wanted) {
            Price p = CACHE.get(id);
            if (p == null || now - p.at > 300_000) {
                busy = true;
                nextRequest = now + 1500;
                fetch(id);
                return;
            }
        }
    }

    private static void fetch(String id) {
        String tag = id.replace(":", "%3A");
        request("https://sky.coflnet.com/api/bazaar/" + tag + "/snapshot").thenCompose(json -> {
            double sell = num(json, "sellPrice"), buy = num(json, "buyPrice");
            if (sell > 0 || buy > 0) {
                CACHE.put(id, new Price(sell, buy, System.currentTimeMillis()));
                return java.util.concurrent.CompletableFuture.completedFuture(null);
            }
            // Not a bazaar item: use lowest BIN
            return request("https://sky.coflnet.com/api/item/price/" + tag + "/bin").thenAccept(bin -> {
                double low = num(bin, "lowest");
                CACHE.put(id, new Price(low, low, System.currentTimeMillis()));
            });
        }).whenComplete((ok, err) -> {
            if (err != null) {
                // keep any old price, retry in about a minute
                Price old = CACHE.get(id);
                long at = System.currentTimeMillis() - 240_000;
                CACHE.put(id, old == null ? new Price(0, 0, at) : new Price(old.instaSell, old.sellOffer, at));
            }
            busy = false;
        });
    }

    private static java.util.concurrent.CompletableFuture<JsonObject> request(String url) {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", "fishprofit/1.0")
                .timeout(Duration.ofSeconds(10)).build();
        return HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString()).thenApply(r -> {
            if (r.statusCode() == 429 || r.statusCode() >= 500) throw new RuntimeException("HTTP " + r.statusCode());
            if (r.statusCode() != 200) return new JsonObject();
            return JsonParser.parseString(r.body()).getAsJsonObject();
        });
    }

    private static double num(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsDouble() : 0;
    }
}
