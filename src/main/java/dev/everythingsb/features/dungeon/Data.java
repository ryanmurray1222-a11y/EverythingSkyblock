package dev.everythingsb.features.dungeon;

import com.google.gson.*;
import dev.everythingsb.util.Market;
import net.fabricmc.loader.api.FabricLoader;
import java.nio.file.*;

/** Fairy soul counts for the quiz, from the NotEnoughUpdates item repository (MIT). Saved for when you're offline. */
final class Data {
    private static final String URL = "https://raw.githubusercontent.com/NotEnoughUpdates/NotEnoughUpdates-REPO/master/constants/fairy_souls.json";
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("everythingsb_dungeons").resolve("souls.json");
    private static volatile JsonObject souls = new JsonObject();
    private static boolean started;

    static void load() {
        if (started) return;
        started = true;
        try { if (Files.exists(FILE)) souls = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject(); }
        catch (Exception e) { System.err.println("[everythingsb] saved souls: " + e); }
        Market.request(URL).thenAccept(json -> {
            souls = json.getAsJsonObject();
            try {
                Files.createDirectories(FILE.getParent());
                Files.writeString(FILE, json.toString());
            } catch (Exception e) { System.err.println("[everythingsb] save souls: " + e); }
        }).exceptionally(e -> { System.err.println("[everythingsb] download souls: " + e); return null; });
    }

    static JsonObject souls() { return souls; }
}
