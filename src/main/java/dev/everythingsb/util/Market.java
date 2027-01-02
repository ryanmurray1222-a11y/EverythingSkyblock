package dev.everythingsb.util;

import bazaarhelper.BazaarData;
import bazaarhelper.BazaarHelper;
import bazaarhelper.BazaarProduct;
import binscout.core.Bazaar;
import binscout.core.PriceBook;
import binscout.core.SkyItem;
import binscout.core.Valuer;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.ItemStack;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** All bazaar prices, lowest BINs and item names at once. Public pages only, no API key. */
public final class Market {
    private static final List<String> TIERS = List.of("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC");
    private static final binscout.core.Config VALUES = new binscout.core.Config();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    private static volatile Map<String, Double> bins = Map.of();
    private static volatile Map<String, String> idByName = Map.of(), nameById = Map.of(), petByName = Map.of();
    private static volatile Map<String, Double> npc = Map.of();
    private static volatile Set<String> accessories = Set.of();
    private static volatile Map<String, String> accessoryTiers = Map.of();
    /** From Hypixel's own item list, so new items show up by themselves. Stat names are upper case. */
    public record Info(String id, String name, String tier, String category, Map<String, Double> stats) {}
    private static volatile Map<String, Info> infos = Map.of();
    public static Map<String, Info> infos() { return infos; }
    private static volatile List<String> names = List.of();
    /** Accessory ID -> better versions of it, from the NotEnoughUpdates item data. */
    private static volatile Map<String, List<String>> accessoryUpgrades = Map.of();
    public static Map<String, List<String>> accessoryUpgrades() { return accessoryUpgrades; }
    private static long nextUpgrades;
    private static long nextNames;
    private static Map<String, BazaarProduct> bazaarSource;
    private static Bazaar bazaar = Bazaar.EMPTY;

    /** Call every tick. Downloads only while on SkyBlock. */
    public static void tick() {
        long now = System.currentTimeMillis();
        if (!BazaarHelper.isOnSkyBlock()) return;
        if (Config.INSTANCE.auctionScan) binscout.AuctionData.tick();
        var auctions = binscout.AuctionData.market();
        if (auctions != bins && !auctions.isEmpty()) {
            Map<String, String> pets = new HashMap<>();
            for (String id : auctions.keySet())
                if (id.matches("[A-Z_]+;[0-5]") && !auctions.containsKey("ENCHANTMENT_" + id.replace(';', '_')))
                    pets.put(title(id.substring(0, id.indexOf(';'))).toLowerCase(), id.substring(0, id.indexOf(';')));
            petByName = pets;
            bins = auctions;
            rebuild();
        }
        if (now > nextUpgrades) {
            nextUpgrades = now + 86_400_000;
            request("https://raw.githubusercontent.com/NotEnoughUpdates/NotEnoughUpdates-REPO/master/constants/misc.json").thenAccept(json -> {
                Map<String, List<String>> out = new HashMap<>();
                json.getAsJsonObject().getAsJsonObject("talisman_upgrades").entrySet().forEach(e -> {
                    List<String> better = new ArrayList<>();
                    e.getValue().getAsJsonArray().forEach(id -> better.add(id.getAsString()));
                    out.put(e.getKey(), better);
                });
                accessoryUpgrades = out;
            }).exceptionally(e -> { nextUpgrades = System.currentTimeMillis() + 300_000; return null; });
        }
        if (now > nextNames) {
            nextNames = now + 86_400_000;
            request("https://api.hypixel.net/v2/resources/skyblock/items").thenAccept(json -> {
                JsonArray items = json.getAsJsonObject().getAsJsonArray("items");
                Map<String, String> ids = new HashMap<>(), byId = new HashMap<>();
                Map<String, Double> sell = new HashMap<>();
                Set<String> acc = new HashSet<>();
                Map<String, String> tiers = new HashMap<>();
                Map<String, Info> details = new HashMap<>();
                for (JsonElement e : items) {
                    JsonObject o = e.getAsJsonObject();
                    if (!o.has("id") || !o.has("name")) continue;
                    String id = o.get("id").getAsString(), name = Stacks.clean(o.get("name").getAsString().replaceAll("%%[a-z_]+%%", ""));
                    ids.putIfAbsent(name.toLowerCase(), id);
                    byId.put(id, name);
                    if (o.has("category")) details.put(id, new Info(id, name, o.has("tier") ? o.get("tier").getAsString() : "COMMON",
                            o.get("category").getAsString(), stats(o)));
                    if (o.has("npc_sell_price")) sell.put(id, o.get("npc_sell_price").getAsDouble());
                    if (o.has("category") && o.get("category").getAsString().equals("ACCESSORY")) {
                        acc.add(name);
                        // Rift accessories only count in the Rift
                        if (!o.has("origin") || !o.get("origin").getAsString().equals("RIFT"))
                            tiers.put(id, o.has("tier") ? o.get("tier").getAsString() : "COMMON");
                    }
                }
                nameById = byId;
                npc = sell;
                accessories = acc;
                accessoryTiers = tiers;
                infos = details;
                idByName = ids;
                rebuild();
            }).exceptionally(e -> { nextNames = System.currentTimeMillis() + 60_000; return null; });
        }
    }

    private static Map<String, Double> stats(JsonObject item) {
        Map<String, Double> out = new HashMap<>();
        if (item.has("stats")) item.getAsJsonObject("stats").entrySet().forEach(e -> {
            if (e.getValue().isJsonPrimitive()) out.put(e.getKey().toUpperCase(), e.getValue().getAsDouble());
        });
        // dungeon items list their stats for each quality
        if (item.has("tiered_stats")) item.getAsJsonObject("tiered_stats").entrySet().forEach(e -> {
            if (e.getValue().isJsonArray() && e.getValue().getAsJsonArray().size() > 0)
                out.putIfAbsent(e.getKey().toUpperCase(), e.getValue().getAsJsonArray().get(0).getAsDouble());
        });
        return out;
    }

    /** Price of a pet at its best rarity that's for sale, or 0. */
    public static double pet(String name) {
        String id = petByName.get(name.toLowerCase());
        if (id != null) for (int tier = 5; tier >= 0; tier--) if (bins.getOrDefault(id + ";" + tier, 0.0) > 0) return bins.get(id + ";" + tier);
        return 0;
    }

    private static synchronized void rebuild() {
        Set<String> all = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        all.addAll(nameById.values());
        petByName.keySet().forEach(p -> all.add(title(p)));
        names = List.copyOf(all);
    }

    public static CompletableFuture<JsonElement> request(String url) {
        return HTTP.sendAsync(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(40))
                .header("User-Agent", "EverythingSkyblock").build(), HttpResponse.BodyHandlers.ofString()).thenApply(r -> {
            if (r.statusCode() != 200) throw new IllegalStateException("HTTP " + r.statusCode());
            return JsonParser.parseString(r.body());
        });
    }

    private static List<String> bazaarNames = List.of();
    private static int bazaarCount;
    /** Display names of everything on the bazaar, sorted. */
    public static List<String> bazaarNames() {
        var latest = BazaarData.latest();
        if (latest.size() != bazaarCount) {
            bazaarCount = latest.size();
            bazaarNames = latest.keySet().stream().map(Market::name).distinct().sorted(String.CASE_INSENSITIVE_ORDER).toList();
        }
        return bazaarNames;
    }

    /** Display names of every item and pet, sorted. */
    public static List<String> names() { return names; }

    public static boolean isPet(String name) { return petByName.containsKey(name.toLowerCase().trim()); }

    /** Every accessory ID with its normal rarity. */
    public static Map<String, String> accessoryTiers() { return accessoryTiers; }

    /** The accessory this menu item is, without its reforge, or null. */
    public static String accessory(ItemStack s) {
        String name = Stacks.name(s).replaceAll("[^A-Za-z0-9' -]", "").trim(), best = null;
        for (String a : accessories) {
            String plain = a.replaceAll("[^A-Za-z0-9' -]", "").trim();
            if (!plain.isEmpty() && (name.equals(plain) || name.endsWith(" " + plain)) && (best == null || a.length() > best.length())) best = a;
        }
        if (best != null) return best;
        // not in the item list: go by the item's own text
        String id = Stacks.id(s);
        if (nameById.containsKey(id)) return nameById.get(id);
        return !name.isEmpty() && Stacks.lore(s).stream().anyMatch(l -> l.contains(" ACCESSORY")) ? name : null;
    }

    public static String name(String id) {
        String known = nameById.get(id);
        return known != null ? known : BazaarData.displayName(id);
    }

    public static String title(String id) {
        StringBuilder out = new StringBuilder();
        for (String w : id.toLowerCase().split("[_ ]"))
            if (!w.isEmpty()) out.append(out.isEmpty() ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        return out.toString();
    }

    private static final java.util.regex.Pattern BOOK = java.util.regex.Pattern.compile("^Enchanted Book \\((.+?) ([IVX]+|\\d+)\\)$");

    /** SkyBlock ID for a display name, or a guess if it isn't known. */
    public static String idFor(String name) {
        var book = BOOK.matcher(name.trim());
        if (book.matches()) {
            String id = BazaarData.idForName(book.group(1) + " " + book.group(2));
            return id != null ? id : "ENCHANTMENT_" + book.group(1).toUpperCase().replace("'", "").replaceAll("[ -]", "_") + "_" + Stacks.level(book.group(2));
        }
        String plain = name.replaceAll("^[^A-Za-z0-9\\[]+", "").replace('’', '\'').trim();
        String id = idByName.get(plain.toLowerCase());
        if (id != null) return id;
        id = BazaarData.idForName(plain);
        return id != null ? id : Items.idFor(plain);
    }

    /** Cost to buy one now. 0 if unknown. */
    public static double buy(String id) {
        BazaarProduct p = BazaarData.product(id);
        if (p != null) return Math.max(0, p.instantBuy());
        return Math.max(0, bins.getOrDefault(id.replace(':', '-'), bins.getOrDefault(id, 0.0)));
    }

    /** What an NPC pays for one, or -1. */
    public static double npcPrice(String id) { return npc.getOrDefault(id, -1.0); }

    /** Like sell, but 0 for things NPCs don't buy when the price source is NPC. For trackers. */
    public static double worth(String id) {
        return Config.INSTANCE.priceMode == Config.PriceMode.NPC ? Math.max(0, npcPrice(id)) : sell(id);
    }

    /** What one is worth to you with your price source setting. 0 if unknown. */
    public static double sell(String id) {
        var mode = Config.INSTANCE.priceMode;
        if (mode == Config.PriceMode.NPC && npc.containsKey(id)) return npc.get(id);
        BazaarProduct p = BazaarData.product(id);
        if (p != null) return Math.max(0, mode == Config.PriceMode.SELL_OFFER ? p.instantBuy() : p.instantSell());
        double bin = buy(id);
        return bin > 0 ? bin : npc.getOrDefault(id, 0.0);
    }

    /** Worth of a dropped item by its chat name, including pets and enchanted books. 0 if unknown. */
    public static double sellByName(String name) {
        String pet = petByName.get(name.replaceAll("^\\[Lvl \\d+]\\s*", "").toLowerCase().trim());
        if (pet != null) for (int tier = 0; tier < 6; tier++) {
            // chat doesn't say the rarity in text, so use the cheapest one
            double v = bins.getOrDefault(pet + ";" + tier, 0.0);
            if (v > 0) return v;
        }
        return sell(idFor(name));
    }

    /** Value of the whole stack with its enchants, stars and other upgrades. */
    public static double value(ItemStack stack) {
        var data = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        if (stack.isEmpty() || data == null) return 0;
        try {
            JsonElement json = new Dynamic<>(NbtOps.INSTANCE, data.copyTag()).convert(JsonOps.INSTANCE).getValue();
            SkyItem item = json.isJsonObject() ? SkyItem.of(json.getAsJsonObject()) : null;
            if (item == null) return 0;
            if (BazaarData.product(item.tag()) != null) return sell(item.tag()) * stack.getCount();
            Double maxed = null;
            double base;
            if (item.isPet()) {
                String key = item.tag().substring(4) + ";" + TIERS.indexOf(item.rarity());
                base = bins.getOrDefault(key, 0.0);
                maxed = bins.containsKey(key + "+200") ? bins.get(key + "+200") : bins.get(key + "+100");
            } else base = item.isRune() ? bins.getOrDefault(item.runeName(), 0.0) : sell(item.tag());
            return Valuer.estimate(item, base, maxed, new PriceBook(bazaar(), bins), VALUES).total() * stack.getCount();
        } catch (RuntimeException e) {
            return sell(Stacks.id(stack)) * stack.getCount();
        }
    }

    private static Bazaar bazaar() {
        var latest = BazaarData.latest();
        if (latest != bazaarSource) {
            Map<String, Bazaar.Price> prices = new HashMap<>();
            latest.forEach((id, p) -> prices.put(id, new Bazaar.Price(p.instantBuy(), p.instantSell())));
            bazaar = new Bazaar(prices);
            bazaarSource = latest;
        }
        return bazaar;
    }
}
