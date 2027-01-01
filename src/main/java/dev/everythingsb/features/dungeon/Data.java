package dev.everythingsb.features.dungeon;

import com.google.gson.*;
import dev.everythingsb.util.Market;
import net.fabricmc.loader.api.FabricLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dungeon data, downloaded from the projects that keep it up to date and saved for when you're offline. No API key.
 * Rooms, secrets and routes: Secret Routes Mod by yourboykyle, wyannnnn, FlameOfWar, 3ppopka and others (GPL-3.0), and
 * Dungeon Rooms Mod by Quantizr. Water board timings: Skyblocker (LGPL-3.0). Fairy souls: NotEnoughUpdates.
 */
final class Data {
    private static final String ROUTES = "https://raw.githubusercontent.com/yourboykyle/SecretRoutes/main/";
    private static final Map<String, String> FILES = Map.of(
            "rooms", ROUTES + "src/main/resources/assets/secretroutesmod/rooms.json",
            "secrets", ROUTES + "src/main/resources/assets/secretroutesmod/secretlocations.json",
            "routes", ROUTES + "fowroutes.json", "routes2", ROUTES + "3ppopkaroutes.json",
            "water", "https://raw.githubusercontent.com/SkyblockerMod/Skyblocker/main/src/main/resources/assets/skyblocker/dungeons/watertimes.json",
            "souls", "https://raw.githubusercontent.com/NotEnoughUpdates/NotEnoughUpdates-REPO/master/constants/fairy_souls.json");
    private static final Path FOLDER = FabricLoader.getInstance().getConfigDir().resolve("everythingsb_dungeons");
    private static final Map<String, JsonElement> LOADED = new ConcurrentHashMap<>();
    private static boolean started;

    /** Called when you enter a dungeon. Uses the saved copy at once, then the newest one. */
    static void load() {
        if (started) return;
        started = true;
        FILES.forEach((name, url) -> {
            Path file = FOLDER.resolve(name + ".json");
            try { if (Files.exists(file)) LOADED.put(name, JsonParser.parseString(Files.readString(file))); }
            catch (Exception e) { System.err.println("[everythingsb] saved " + name + ": " + e); }
            Market.request(url).thenAccept(json -> {
                LOADED.put(name, json);
                try {
                    Files.createDirectories(FOLDER);
                    Files.writeString(file, json.toString());
                } catch (Exception e) { System.err.println("[everythingsb] save " + name + ": " + e); }
            }).exceptionally(e -> { System.err.println("[everythingsb] download " + name + ": " + e); return null; });
        });
    }

    static JsonObject object(String name) {
        JsonElement e = LOADED.get(name);
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
    }

    static JsonArray array(String name) {
        JsonElement e = LOADED.get(name);
        return e != null && e.isJsonArray() ? e.getAsJsonArray() : new JsonArray();
    }

    static String missing() {
        List<String> out = new ArrayList<>(FILES.keySet());
        out.removeAll(LOADED.keySet());
        Collections.sort(out);
        return String.join(", ", out);
    }
}
