package dev.everythingsb.features.dungeon;

import dev.everythingsb.core.Tracker;
import dev.everythingsb.core.Ui;
import dev.everythingsb.util.Config;
import dev.everythingsb.util.Stacks;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/**
 * One secret at a time: where to walk, etherwarp, break blocks, blow up walls and click. Routes are recorded while you play:
 * the run through a room with the most secrets is kept, and the faster one if two have the same.
 */
final class Routes {
    static final int PATH = Ui.ACCENT, WARP = Ui.PURPLE, MINE = Ui.GOLD, TNT = Ui.RED, CLICK = Ui.BLUE, SECRET = Ui.GREEN;
    private record Step(List<BlockPos> path, List<BlockPos> warps, List<BlockPos> mines, List<BlockPos> tnts, List<BlockPos> clicks,
                        String type, BlockPos secret) {}
    private record Gone(String type, BlockPos at, long when) {}

    private Room room;
    private boolean other;
    private List<Step> steps = List.of();
    private final Set<BlockPos> done = new HashSet<>();
    private int at, warp;
    private long movedOn;

    // recording
    private Book.Step now = new Book.Step();
    private final List<Book.Step> made = new ArrayList<>();
    private final Set<BlockPos> hit = new LinkedHashSet<>();
    private Map<Integer, Gone> near = new HashMap<>();
    private final Deque<Gone> gone = new ArrayDeque<>();
    private BlockPos clicked, before;
    private long clickedAt, began, lastMade;

    private static int slot() { return Config.INSTANCE.dungeonOtherRoutes ? 1 : 0; }

    void enter(Room next) {
        if (next == room && other == Config.INSTANCE.dungeonOtherRoutes) return;
        if (next != room) keep();
        room = next;
        other = Config.INSTANCE.dungeonOtherRoutes;
        at = warp = 0;
        restart();
        show();
    }

    private void show() {
        steps = List.of();
        if (room == null) return;
        Book.Route r = room.entry().routes[slot()];
        if (r == null) return;
        List<Step> out = new ArrayList<>();
        for (Book.Step s : r.steps) out.add(new Step(world(s.path), world(s.warps), world(s.mines), world(s.tnts), world(s.clicks), s.type, s.secret == null ? null : world(s.secret)));
        steps = out;
    }

    private BlockPos world(int[] p) { return room.world(p[0], p[1], p[2]); }
    private List<BlockPos> world(List<int[]> list) { return list.stream().map(this::world).toList(); }
    private int[] local(BlockPos p) { BlockPos l = room.local(p); return new int[] {l.getX(), l.getY(), l.getZ()}; }

    void forget() { keep(); room = null; steps = List.of(); done.clear(); restart(); }

    // ---- recording

    private void restart() {
        now = new Book.Step();
        made.clear(); hit.clear(); gone.clear();
        near = new HashMap<>();
        clicked = before = null;
        began = System.currentTimeMillis();
    }

    /** Leaving a room: is what you just did better than what's saved? */
    private void keep() {
        if (room == null || made.isEmpty() || !Config.INSTANCE.dungeonRecord) return;
        Book.Route old = room.entry().routes[slot()];
        long took = lastMade - began;
        if (old != null && (old.steps.size() > made.size() || old.steps.size() == made.size() && old.millis <= took)) return;
        Book.Route best = new Book.Route();
        best.steps = new ArrayList<>(made);
        best.millis = took;
        room.entry().routes[slot()] = best;
        Book.changed();
    }

    void clear() {
        if (room == null) return;
        room.entry().routes[slot()] = null;
        Book.changed();
        restart();
        show();
    }

    private static boolean same(int[] a, int[] b) { return Arrays.equals(a, b); }
    private static void add(List<int[]> list, int[] p) { if (list.stream().noneMatch(o -> same(o, p))) list.add(p); }

    private void record(Minecraft mc) {
        long time = System.currentTimeMillis();
        BlockPos me = Room.at(mc.player);
        if (before != null && !me.equals(before)) {
            double moved = Math.sqrt(Math.pow(me.getX() - before.getX(), 2) + Math.pow(me.getY() - before.getY(), 2) + Math.pow(me.getZ() - before.getZ(), 2));
            BlockPos under = new BlockPos(me.getX(), me.getY() - 1, me.getZ());
            if (moved > 4 && mc.player.isShiftKeyDown() && Stacks.id(mc.player.getMainHandItem()).startsWith("ASPECT_OF_THE_")) { add(now.warps, local(under)); now.path.clear(); }
            int[] last = now.path.isEmpty() ? null : now.path.getLast(), here = local(me);
            if (last == null || Math.abs(last[0] - here[0]) + Math.abs(last[1] - here[1]) + Math.abs(last[2] - here[2]) >= 3) now.path.add(here);
        }
        before = me;
        // blocks you hit that are really gone now
        hit.removeIf(p -> { if (!Room.air(p)) return false; add(now.mines, local(p)); return true; });
        // items and bats that were next to you and just disappeared
        Map<Integer, Gone> seen = new HashMap<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            String kind = e.getClass().getSimpleName();
            if (kind.equals("ItemEntity") && e.distanceTo(mc.player) < 6) seen.put(e.getId(), new Gone("item", Room.at(e), time));
            else if (kind.equals("Bat") && e.distanceTo(mc.player) < 25) seen.put(e.getId(), new Gone("bat", Room.at(e), time));
        }
        near.forEach((id, g) -> { if (!seen.containsKey(id)) gone.addLast(new Gone(g.type(), g.at(), time)); });
        near = seen;
        while (!gone.isEmpty() && time - gone.getFirst().when() > 1500) gone.removeFirst();
    }

    /** You hit a block. */
    void attacked(BlockPos p, String held) {
        if (room == null) return;
        if (held.contains("DUNGEONBREAKER")) hit.add(p);
        boom(p, held);
    }

    private void boom(BlockPos p, String held) { if (held.equals("SUPERBOOM_TNT") || held.equals("INFINITE_SUPERBOOM_TNT")) add(now.tnts, local(p)); }

    /** The secret count went up. Find out which one it was, unless a teammate got it somewhere else in the room. */
    private void learn() {
        long time = System.currentTimeMillis();
        String type = "";
        BlockPos where = null;
        if (clicked != null && time - clickedAt < 2000) { type = "interact"; where = clicked; }
        else for (Gone g : gone) if (where == null || g.type().equals("item")) { type = g.type(); where = g.at(); }
        if (where == null) return;
        int[] spot = local(where);
        clicked = null;
        gone.clear();
        int reach = type.equals("interact") ? 0 : type.equals("bat") ? 12 : 2;
        List<Book.Spot> spots = room.entry().spots;
        boolean old = false;
        for (Book.Spot s : spots) if (s.type.equals(type) && Math.abs(s.at[0] - spot[0]) <= reach && Math.abs(s.at[1] - spot[1]) <= reach && Math.abs(s.at[2] - spot[2]) <= reach) old = true;
        if (!old) { spots.add(new Book.Spot(type, spot)); Book.changed(); }
        for (Book.Step s : made) if (s.secret != null && same(s.secret, spot)) return;
        now.clicks.removeIf(c -> same(c, spot));
        now.type = type;
        now.secret = spot;
        made.add(now);
        lastMade = time;
        now = new Book.Step();
    }

    // ---- following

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
    void tick(Minecraft mc) {
        if (room != null && Config.INSTANCE.dungeonRecord) record(mc);
        Step s = step();
        if (s == null) return;
        while (warp < s.warps().size() && far(s.warps().get(warp)) < 2.5) warp++;
        if (s.type().equals("item") && s.secret() != null && far(s.secret()) < 1.6) finish();
    }

    private void finish() {
        if (System.currentTimeMillis() - movedOn < 800) return;
        Step s = step();
        if (s != null && s.secret() != null) done.add(s.secret());
        move(1);
    }

    /** You clicked a block. */
    void clicked(BlockPos p, String held) {
        if (room == null) return;
        String block = Room.block(p);
        if (block.equals("chest") || block.equals("trapped_chest") || block.equals("lever") || block.contains("head") || block.contains("skull")) {
            add(now.clicks, local(p));
            clicked = p;
            clickedAt = System.currentTimeMillis();
        }
        boom(p, held);
        done.add(p);
        Step s = step();
        if (s != null && p.equals(s.secret())) finish();
    }

    /** The action bar's secret count went up. */
    void counted(int total) {
        if (room == null) return;
        if (room.entry().secrets != total) { room.entry().secrets = total; Book.changed(); }
        Step s = step();
        if (s != null && s.secret() != null && far(s.secret()) < (s.type().equals("bat") ? 25 : 7)) finish();
        if (Config.INSTANCE.dungeonRecord) learn();
    }

    void draw(float partial) {
        if (room == null) return;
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
            for (BlockPos p : s.tnts()) if (!Room.air(p)) { Draw.box(p, TNT); Draw.label("Superboom", p, 0, TNT); }
            for (BlockPos p : s.clicks()) if (!done.contains(p)) { Draw.box(p, CLICK); Draw.label("Click", p, 0, CLICK); }
            if (s.secret() != null) { Draw.box(s.secret(), SECRET); Draw.label(what(s.type()), s.secret(), 0, SECRET); }
            BlockPos next = warp < s.warps().size() ? s.warps().get(warp) : s.secret();
            if (next != null) Draw.pointer(Room.center(next), warp < s.warps().size() ? WARP : SECRET, partial);
        }
        if (Config.INSTANCE.dungeonAllSecrets || steps.isEmpty()) for (Book.Spot spot : room.entry().spots) {
            BlockPos p = world(spot.at);
            if (done.contains(p)) continue;
            Draw.box(p, CLICK);
            Draw.label(what(spot.type), p, 0, CLICK);
        }
    }

    private static String what(String type) {
        return switch (type) { case "interact" -> "Secret: click"; case "item" -> "Secret: item"; case "bat" -> "Secret: bat"; default -> "Go here"; };
    }

    void rows(List<Tracker.Row> rows) {
        if (room == null) return;
        Step s = step();
        if (steps.isEmpty()) {
            int known = room.entry().spots.size(), all = room.entry().secrets;
            if (known > 0) rows.add(Tracker.Row.value("Secrets known", all > 0 ? known + " of " + all : String.valueOf(known), SECRET));
            if (Config.INSTANCE.dungeonRecord && all > 0) rows.add(Tracker.Row.tip("No route yet. Find the secrets and yours is saved."));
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
