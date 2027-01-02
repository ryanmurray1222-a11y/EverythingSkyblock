package dev.everythingsb.features.dungeon;

import com.google.gson.*;
import net.fabricmc.loader.api.FabricLoader;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Everything this mod has learned about dungeons: rooms, where their secrets are, routes and water board times. It all comes
 * from playing. config/everythingsb_rooms.json is yours; src/main/resources/everythingsb_rooms.json ships with the mod and has
 * the same format, so copying the first over the second gives everyone what you've recorded.
 */
final class Book {
    /** Positions are x, y, z inside the room. */
    static final class Step {
        List<int[]> path = new ArrayList<>(), warps = new ArrayList<>(), mines = new ArrayList<>(), tnts = new ArrayList<>(), clicks = new ArrayList<>();
        String type = "";
        int[] secret;
    }
    static final class Spot {
        String type;
        int[] at;
        Spot() {}
        Spot(String type, int[] at) { this.type = type; this.at = at; }
    }
    static final class Route {
        List<Step> steps = new ArrayList<>();
        long millis;
    }
    static final class Entry {
        String name = "";
        int tiles, secrets;
        int[] columns = {};
        List<Spot> spots = new ArrayList<>();
        /** Two sets, so you can keep two routes for a room. Null where there's none. */
        Route[] routes = new Route[2];
    }
    /** One solved water board: which blocks were out when the water started, and when each lever was used. */
    static final class Flow {
        int start;
        long millis;
        List<String> levers = new ArrayList<>();
        List<Double> seconds = new ArrayList<>();
    }
    private static final class Saved {
        List<Entry> rooms = new ArrayList<>();
        Map<String, Flow> water = new HashMap<>();
        Map<String, String> levers = new HashMap<>();
    }

    private static final Gson GSON = new Gson();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("everythingsb_rooms.json");
    private static Saved mine, shipped;
    private static boolean changed;

    private static Saved read(Reader in) {
        Saved s = GSON.fromJson(in, Saved.class);
        if (s == null || s.rooms == null || s.water == null || s.levers == null) return new Saved();
        for (Entry e : s.rooms) if (e.routes == null || e.routes.length != 2) e.routes = new Route[2];
        return s;
    }

    static void load() {
        if (mine != null) return;
        mine = shipped = new Saved();
        try (var in = Book.class.getResourceAsStream("/everythingsb_rooms.json")) {
            if (in != null) shipped = read(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (Exception e) { System.err.println("[everythingsb] shipped rooms: " + e); }
        if (!Files.exists(FILE)) return;
        try (var in = Files.newBufferedReader(FILE)) { mine = read(in); }
        catch (Exception e) {
            System.err.println("[everythingsb] rooms: " + e);
            // never write over a file that couldn't be read
            try { Files.copy(FILE, FILE.resolveSibling("everythingsb_rooms_broken.json"), StandardCopyOption.REPLACE_EXISTING); } catch (IOException x) { System.err.println("[everythingsb] rooms: " + x); }
        }
    }

    static void changed() { changed = true; }

    static void save() {
        if (!changed || mine == null) return;
        changed = false;
        try {
            Path part = FILE.resolveSibling("everythingsb_rooms.tmp");
            Files.writeString(part, GSON.toJson(mine));
            Files.move(part, FILE, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) { System.err.println("[everythingsb] save rooms: " + e); }
    }

    static int rooms() { return mine == null ? 0 : mine.rooms.size(); }

    /** How much of two rooms is the same, 0 to 1. Empty columns say nothing, so they don't count. */
    static double alike(int[] a, int[] b) {
        if (a.length != b.length) return 0;
        int same = 0, all = 0;
        for (int i = 0; i < a.length; i++) {
            if (a[i] == 0 && b[i] == 0) continue;
            all++;
            if (a[i] == b[i]) same++;
        }
        return all < 10 ? 0 : same / (double) all;
    }

    /** The saved room most like this one, or null. Walls get blown up and doors open, so it doesn't have to be exact. */
    static Entry find(int[] columns) {
        Entry best = best(mine.rooms, columns);
        if (best != null) return best;
        Entry given = best(shipped.rooms, columns);
        if (given == null) return null;
        // your own copy, so what you record is added to it
        Entry copy = GSON.fromJson(GSON.toJson(given), Entry.class);
        mine.rooms.add(copy);
        changed = true;
        return copy;
    }

    private static Entry best(List<Entry> rooms, int[] columns) {
        Entry best = null;
        double top = 0.65;
        for (Entry e : rooms) {
            double now = alike(e.columns, columns);
            if (now >= top) { top = now; best = e; }
        }
        return best;
    }

    static Entry add(int[] columns, int tiles) {
        Entry e = new Entry();
        e.columns = columns;
        e.tiles = tiles;
        e.name = "Room " + (mine.rooms.size() + 1);
        mine.rooms.add(e);
        changed = true;
        return e;
    }

    static Flow flow(String board) { Flow f = mine.water.get(board); return f != null ? f : shipped.water.get(board); }
    static void flow(String board, Flow f) {
        Flow old = flow(board);
        if (old != null && old.millis <= f.millis) return;
        mine.water.put(board, f);
        changed = true;
    }
    static String lever(String at) { String s = mine.levers.get(at); return s != null ? s : shipped.levers.get(at); }
    static void lever(String at, String what) { if (!what.equals(mine.levers.put(at, what))) changed = true; }
}
