package dev.everythingsb.features.dungeon;

import com.google.gson.*;
import dev.everythingsb.core.Tracker;
import dev.everythingsb.core.Ui;
import dev.everythingsb.util.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** One secret at a time: where to walk, etherwarp, break blocks, blow up walls and click. */
final class Routes {
    static final int PATH = Ui.ACCENT, WARP = Ui.PURPLE, MINE = Ui.GOLD, TNT = Ui.RED, CLICK = Ui.BLUE, SECRET = Ui.GREEN;
    private record Step(List<BlockPos> path, List<BlockPos> warps, List<BlockPos> mines, List<BlockPos> tnts, List<BlockPos> clicks,
                        String type, BlockPos secret) {}
    private record Spot(String name, BlockPos at) {}

    private Room room;
    private boolean other;
    private List<Step> steps = List.of();
    private List<Spot> spots = List.of();
    private final Set<BlockPos> done = new HashSet<>();
    private int at, warp;
    private long movedOn;

    private static List<BlockPos> list(Room room, JsonObject step, String name) {
        List<BlockPos> out = new ArrayList<>();
        if (step.has(name) && step.get(name).isJsonArray()) for (JsonElement e : step.getAsJsonArray(name)) out.add(pos(room, e));
        return out;
    }

    private static BlockPos pos(Room room, JsonElement e) {
        JsonArray a = e.getAsJsonArray();
        return room.world((int) Math.floor(a.get(0).getAsDouble()), (int) Math.floor(a.get(1).getAsDouble()), (int) Math.floor(a.get(2).getAsDouble()));
    }

    void enter(Room next) {
        boolean source = Config.INSTANCE.dungeonOtherRoutes;
        if (next == room && source == other) return;
        room = next;
        other = source;
        steps = List.of();
        spots = List.of();
        at = warp = 0;
        if (room == null) return;
        JsonObject all = Data.object(source ? "routes2" : "routes");
        if (all.size() == 0) { room = null; return; } // not downloaded yet, try again
        double best = Double.MAX_VALUE;
        // some rooms have a second route from another door: take the one that starts closest
        for (String key : List.of(room.name(), room.name() + ":1", room.name() + ":2")) {
            if (!all.has(key) || !all.get(key).isJsonArray()) continue;
            List<Step> route = new ArrayList<>();
            for (JsonElement e : all.getAsJsonArray(key)) {
                JsonObject s = e.getAsJsonObject(), secret = s.has("secret") && s.get("secret").isJsonObject() ? s.getAsJsonObject("secret") : new JsonObject();
                route.add(new Step(list(room, s, "locations"), list(room, s, "etherwarps"), list(room, s, "mines"), list(room, s, "tnts"), list(room, s, "interacts"),
                        secret.has("type") ? secret.get("type").getAsString() : "", secret.has("location") ? pos(room, secret.get("location")) : null));
            }
            if (route.isEmpty()) continue;
            Step first = route.getFirst();
            double far = first.path().isEmpty() ? 1000 : far(first.path().getFirst());
            if (far < best) { best = far; steps = route; }
        }
        JsonElement saved = Data.object("secrets").get(room.name());
        if (saved == null) for (var e : Data.object("secrets").entrySet()) if (e.getKey().equalsIgnoreCase(room.name())) saved = e.getValue();
        if (saved == null || !saved.isJsonArray()) return;
        List<Spot> out = new ArrayList<>();
        for (JsonElement e : saved.getAsJsonArray()) {
            JsonObject o = e.getAsJsonObject();
            out.add(new Spot(o.get("secretName").getAsString(), room.world(o.get("x").getAsInt(), o.get("y").getAsInt(), o.get("z").getAsInt())));
        }
        spots = out;
    }

    void forget() { room = null; steps = List.of(); spots = List.of(); done.clear(); }

    private static double far(BlockPos p) {
        var me = Minecraft.getInstance().player;
        return Math.sqrt(Math.pow(p.getX() + 0.5 - me.getX(), 2) + Math.pow(p.getY() + 0.5 - me.getY(), 2) + Math.pow(p.getZ() + 0.5 - me.getZ(), 2));
    }

    private Step step() { return at < steps.size() ? steps.get(at) : null; }

    void move(int by) {
        at = Math.clamp(at + by, 0, steps.size());
        warp = 0;
        movedOn = System.currentTimeMillis();
    }

    /** Passing the finish of a step moves on by itself. Secrets are noticed by clicked() and counted(). */
    void tick() {
        Step s = step();
        if (s == null) return;
        while (warp < s.warps().size() && far(s.warps().get(warp)) < 2.5) warp++;
        boolean pickup = s.type().equals("item") && s.secret() != null && far(s.secret()) < 1.6;
        boolean leave = (s.type().startsWith("exit") || s.type().equals("dummy")) && s.secret() != null && far(s.secret()) < 3;
        if (pickup || leave) finish();
    }

    private void finish() {
        if (System.currentTimeMillis() - movedOn < 800) return;
        Step s = step();
        if (s != null && s.secret() != null) done.add(s.secret());
        move(1);
    }

    /** You clicked a chest, lever or skull. */
    void clicked(BlockPos p) {
        done.add(p);
        Step s = step();
        if (s != null && p.equals(s.secret())) finish();
    }

    /** The action bar's secret count went up. */
    void counted() {
        Step s = step();
        if (s != null && s.secret() != null && far(s.secret()) < (s.type().equals("bat") ? 25 : 7)) finish();
    }

    boolean found() { return !steps.isEmpty(); }

    void draw(float partial) {
        Step s = step();
        if (s != null) {
            List<Vec3> path = new ArrayList<>();
            for (BlockPos p : s.path()) path.add(new Vec3(p.getX() + 0.5, p.getY() + 0.1, p.getZ() + 0.5));
            Draw.path(path, PATH, 4);
            for (int i = warp; i < s.warps().size(); i++) {
                Draw.box(s.warps().get(i), WARP);
                Draw.label("Etherwarp " + (i + 1), s.warps().get(i), 0, WARP);
            }
            boolean first = true;
            for (BlockPos p : s.mines()) {
                if (Room.air(p)) continue;
                Draw.box(p, MINE);
                if (first) Draw.label("Dungeonbreaker", p, 0, MINE);
                first = false;
            }
            for (BlockPos p : s.tnts()) { Draw.box(p, TNT); Draw.label("Superboom", p, 0, TNT); }
            for (BlockPos p : s.clicks()) if (!done.contains(p)) { Draw.box(p, CLICK); Draw.label("Click", p, 0, CLICK); }
            if (s.secret() != null) { Draw.box(s.secret(), SECRET); Draw.label(what(s.type()), s.secret(), 0, SECRET); }
            BlockPos next = warp < s.warps().size() ? s.warps().get(warp) : s.secret();
            if (next != null) Draw.pointer(Room.center(next), warp < s.warps().size() ? WARP : SECRET, partial);
        }
        if (Config.INSTANCE.dungeonAllSecrets || steps.isEmpty()) for (Spot spot : spots) {
            if (done.contains(spot.at())) continue;
            Draw.box(spot.at(), CLICK);
            Draw.label(spot.name(), spot.at(), 0, CLICK);
        }
    }

    private static String what(String type) {
        return switch (type) { case "interact" -> "Secret: click"; case "item" -> "Secret: item"; case "bat" -> "Secret: bat"; case "prince" -> "Prince"; default -> "Go here"; };
    }

    void rows(List<Tracker.Row> rows) {
        if (room == null) return;
        Step s = step();
        if (steps.isEmpty()) {
            if (!spots.isEmpty()) rows.add(Tracker.Row.tip("No route for this room, showing its secrets"));
            return;
        }
        rows.add(Tracker.Row.value("Route", s == null ? "finished" : "step " + (at + 1) + " of " + steps.size(), SECRET));
        if (s == null) return;
        if (warp < s.warps().size()) rows.add(Tracker.Row.value("Etherwarp", (warp + 1) + " of " + s.warps().size(), WARP));
        long left = s.mines().stream().filter(p -> !Room.air(p)).count();
        if (left > 0) rows.add(Tracker.Row.value("Dungeonbreaker", left + " blocks", MINE));
        if (!s.tnts().isEmpty()) rows.add(Tracker.Row.value("Superboom", String.valueOf(s.tnts().size()), TNT));
        rows.add(Tracker.Row.value("Then", what(s.type()), SECRET));
    }
}
