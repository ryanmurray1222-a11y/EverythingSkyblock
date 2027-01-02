package dev.everythingsb.features.dungeon;

import dev.everythingsb.core.Tracker;
import dev.everythingsb.core.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import java.util.*;

/**
 * Reads the water board, works out where the water would go and says which levers to flip. Once you've solved a board by
 * yourself in one go, your own lever times for it are shown next time if they're faster.
 */
final class Water extends Puzzle {
    private static final List<String> BLOCKS = List.of("coal_block", "gold_block", "quartz_block", "diamond_block", "emerald_block", "terracotta");
    private static final List<String> DOORS = List.of("purple", "orange", "blue", "lime", "red");
    private static final int SIDE = 12;

    private record Piece(int right, int y, int block) {}
    private List<Piece> pieces = List.of();
    private List<BlockPos> levers = List.of();
    private int front, top, bottom;
    private final Map<Integer, Set<Integer>> holes = new HashMap<>();

    private int closed, state = -1, planned = -1;
    private boolean running;
    private List<Integer> plan = List.of();
    private String problem = "";
    private long wetAt;
    /** Doors that should be closed once the water has got there. */
    private int expected;

    /** A lever you flipped, to see what it moves. */
    private String tried = "";
    private int triedState;
    private boolean triedRunning;
    private long triedAt;

    private Book.Flow mine, making;
    private int next;
    private long began;
    private String board = "";

    private static String plain(int block) { return BLOCKS.get(block).replace("_block", ""); }

    @Override String name() { return "Water Board"; }
    @Override void reset() {
        pieces = List.of(); levers = List.of(); holes.clear();
        closed = 0; state = planned = -1; running = false; plan = List.of(); problem = ""; wetAt = 0;
        tried = ""; mine = making = null; next = 0; began = 0; board = "";
    }

    @Override
    boolean here(Minecraft mc, Board room) {
        levers = room.find("lever");
        if (levers.size() < 7) return false;
        // the blocks on the board sit in two layers: in the water's way, or pulled back behind it
        Map<Integer, Integer> layers = new HashMap<>();
        for (String b : BLOCKS) for (BlockPos p : room.find(b)) layers.merge(room.ahead(p), 1, Integer::sum);
        int best = 0;
        for (int layer : layers.keySet()) for (int first : new int[] {layer - 1, layer}) {
            int blocks = layers.getOrDefault(first, 0) + layers.getOrDefault(first + 1, 0), air = 0;
            for (int y = 62; y <= 78; y++) for (int r = -8; r <= 8; r++) if (Room.air(room.at(r, y, first))) air++;
            if (blocks * 1000 + air > best) { best = blocks * 1000 + air; front = first; }
        }
        List<Piece> found = new ArrayList<>();
        Set<Integer> kinds = new HashSet<>();
        for (int i = 0; i < BLOCKS.size(); i++) for (BlockPos p : room.find(BLOCKS.get(i))) {
            int ahead = room.ahead(p);
            if (ahead != front && ahead != front + 1) continue;
            Piece piece = new Piece(room.right(p), p.getY(), i);
            if (!found.contains(piece)) found.add(piece);
            kinds.add(i);
        }
        if (kinds.size() < 4) return false;
        found.sort(Comparator.comparingInt(Piece::block).thenComparingInt(Piece::y).thenComparingInt(Piece::right));
        pieces = found;
        top = found.stream().mapToInt(Piece::y).max().getAsInt() + 1;
        int lowest = found.stream().mapToInt(Piece::y).min().getAsInt();
        // the coloured holes below the board
        holes.clear();
        bottom = lowest - 1;
        for (int y = lowest + 2; y >= lowest - 16; y--) for (int r = -SIDE; r <= SIDE; r++) for (int a = front - 1; a <= front + 1; a++) {
            String b = room.block(r, y, a);
            for (int d = 0; d < DOORS.size(); d++) if (b.startsWith(DOORS.get(d) + "_")) {
                holes.computeIfAbsent(d, k -> new HashSet<>()).add((r + 50) * 1000 + y);
                bottom = Math.min(bottom, y);
            }
        }
        return true;
    }

    private boolean water(Board room) {
        for (int y = top + 1; y >= bottom; y--) for (int r = -SIDE; r <= SIDE; r++) if (room.block(r, y, front).equals("water")) return true;
        return false;
    }

    /** One bit for each block type: is its first piece in the water's way? */
    private int state(Board room) {
        int out = 0;
        for (int i = pieces.size() - 1; i >= 0; i--) {
            Piece p = pieces.get(i);
            boolean there = room.block(p.right(), p.y(), front).equals(BLOCKS.get(p.block()));
            out = there ? out | 1 << p.block() : out & ~(1 << p.block());
        }
        return out;
    }

    /** Doors are walls of wool between the levers and the board. */
    private int closed(Board room) {
        int out = 0;
        for (int d = 0; d < DOORS.size(); d++) {
            String wool = DOORS.get(d) + "_wool";
            for (int y = 52; y <= 66; y++) for (int a = -14; a < front - 1; a++) for (int r = -2; r <= 2; r++) if (room.block(r, y, a).equals(wool)) out |= 1 << d;
        }
        return out;
    }

    private Flow read(Board room) {
        Flow f = new Flow(SIDE * 2 + 1, top + 2 - bottom);
        int high = f.height - 1 + bottom;
        for (int r = -SIDE; r <= SIDE; r++) for (int y = bottom; y <= high; y++) {
            String b = room.block(r, y, front);
            f.wall[r + SIDE][high - y] = !b.equals("air") && !b.equals("water");
        }
        for (Piece p : pieces) {
            int x = p.right() + SIDE, y = high - p.y();
            if (x < 0 || x >= f.width || y < 0 || y >= f.height) continue;
            f.wall[x][y] = false;
            f.lever[x][y] = p.block();
            f.out[x][y] = room.block(p.right(), p.y(), front).equals(BLOCKS.get(p.block()));
        }
        // the hole is the coloured square itself or the one above it
        holes.forEach((door, all) -> all.forEach(at -> {
            int x = at / 1000 - 50 + SIDE, y = high - at % 1000;
            for (int up = 0; up <= 1; up++) if (x >= 0 && x < f.width && y - up >= 0 && y - up < f.height) f.hole[x][y - up] = door;
        }));
        f.from = SIDE;
        return f;
    }

    private static String key(Board room, BlockPos p) { return room.right(p) + " " + p.getY() + " " + room.ahead(p); }

    /** What a lever moves: learned, or else the block type it's next to. The one in the middle is for the water. */
    private String use(Board room, BlockPos p) {
        String known = Book.lever(key(room, p));
        if (known != null) return known;
        if (Math.abs(room.right(p)) <= 1) return "water";
        String best = "";
        double far = 3.5;
        for (int x = -3; x <= 3; x++) for (int y = -3; y <= 3; y++) for (int z = -3; z <= 3; z++) {
            double d = Math.sqrt(x * x + y * y + z * z);
            String b = Room.block(new BlockPos(p.getX() + x, p.getY() + y, p.getZ() + z));
            if (d < far && BLOCKS.contains(b)) { far = d; best = b.replace("_block", ""); }
        }
        return best;
    }

    private BlockPos lever(Board room, String what) {
        for (BlockPos p : levers) if (use(room, p).equals(what)) return p;
        return null;
    }

    @Override
    void tick(Minecraft mc, Board room) {
        int was = closed;
        boolean wasRunning = running;
        running = water(room);
        closed = closed(room);
        state = state(room);
        if (running && !wasRunning) wetAt = System.currentTimeMillis();
        learn();
        if (closed == 0) {
            if (was != 0 && making != null && !making.seconds.isEmpty()) {
                making.millis = System.currentTimeMillis() - began;
                Book.flow(board, making);
            }
            making = mine = null;
            plan = List.of();
            problem = "";
            return;
        }
        if (board.isEmpty()) {
            StringBuilder s = new StringBuilder();
            for (Piece p : pieces) s.append(p.right()).append(',').append(p.y()).append(',').append(p.block()).append(';');
            board = Integer.toHexString(s.toString().hashCode()) + "/" + closed;
            mine = running ? null : Book.flow(board);
        }
        if (running) return;
        // a saved run that didn't open everything: work it out instead
        if (mine != null && next >= mine.levers.size() && began > 0) mine = null;
        if (planned == state * 64 + closed) return;
        planned = state * 64 + closed;
        Flow flow = read(room);
        plan = holes.size() < DOORS.size() ? List.of() : flow.solve(BLOCKS.size(), closed);
        expected = plan.isEmpty() ? -1 : closed ^ flow.reach(plan.getFirst());
        problem = holes.size() < DOORS.size() ? "Can't see all five holes of the board" : plan.isEmpty() ? "No way found with the levers like this" : "";
    }

    /** Watches what moved after you flipped a lever. */
    private void learn() {
        if (tried.isEmpty() || System.currentTimeMillis() - triedAt < 1200) return;
        int moved = state ^ triedState;
        if (Integer.bitCount(moved) == 1) Book.lever(tried, plain(Integer.numberOfTrailingZeros(moved)));
        else if (moved == 0 && running != triedRunning) Book.lever(tried, "water");
        tried = "";
    }

    @Override
    void clicked(Board room, BlockPos at) {
        if (!levers.contains(at) || pieces.isEmpty()) return;
        long time = System.currentTimeMillis();
        String what = use(room, at);
        // two levers at once can't be told apart
        tried = tried.isEmpty() ? key(room, at) : "";
        triedState = state; triedRunning = running; triedAt = time;
        if (began == 0) {
            if (mine != null && !what.equals("water")) return;
            if (!what.equals("water") || closed == 0) return;
            began = time;
            making = new Book.Flow();
            making.start = state;
            if (mine != null && mine.start != state) mine = null;
        } else if (mine != null && next < mine.levers.size() && mine.levers.get(next).equals(what)) next++;
        if (making != null && !what.isEmpty() && (time != began)) {
            making.levers.add(what);
            making.seconds.add((time - began) / 1000.0);
        } else if (making != null) { making.levers.add("water"); making.seconds.add(0.0); if (mine != null) next = 1; }
    }

    /** Levers to use now, and how long to wait for each. */
    private Map<String, Double> now() {
        Map<String, Double> out = new LinkedHashMap<>();
        if (closed == 0) return out;
        if (mine != null) {
            if (began == 0) {
                for (int i = 0; i < BLOCKS.size(); i++) if (((mine.start ^ state) >> i & 1) == 1) out.put(plain(i), 0.0);
                if (out.isEmpty()) out.put("water", 0.0);
            } else for (int i = next; i < mine.levers.size(); i++) out.putIfAbsent(mine.levers.get(i), mine.seconds.get(i) - (System.currentTimeMillis() - began) / 1000.0);
            return out;
        }
        if (running) {
            // as soon as the doors have moved, or after long enough for the water to get to the bottom
            out.put("water", closed == expected ? 0 : Math.max(0, 15 - (System.currentTimeMillis() - wetAt) / 1000.0));
            return out;
        }
        if (plan.isEmpty()) return out;
        for (int i = 0; i < BLOCKS.size(); i++) if ((plan.getFirst() >> i & 1) == 1) out.put(plain(i), 0.0);
        if (out.isEmpty()) out.put("water", 0.0);
        return out;
    }

    @Override
    void draw(Board room, float partial) {
        boolean first = true;
        for (var e : now().entrySet()) {
            BlockPos p = lever(room, e.getKey());
            if (p == null) continue;
            boolean go = e.getValue() <= 0.05;
            int color = go ? Ui.GREEN : Ui.GOLD;
            Draw.box(p, color);
            Draw.label(go ? "CLICK" : String.format("%.1fs", e.getValue()), p, 0, color);
            if (first) Draw.pointer(Room.center(p), color, partial);
            first = false;
        }
    }

    @Override
    void rows(List<Tracker.Row> rows) {
        if (closed == 0) return;
        if (!problem.isEmpty() && mine == null && !running) rows.add(Tracker.Row.tip(problem));
        var now = now();
        if (now.isEmpty()) return;
        boolean off = running && mine == null;
        rows.add(Tracker.Row.value(off ? "Water off" : "Flip", off ? now.get("water") > 0 ? String.format("in %.0fs", now.get("water")) : "now" : String.join(", ", now.keySet()), Ui.GREEN));
        if (mine != null) rows.add(Tracker.Row.tip("Your own times for this board"));
        else if (plan.size() > 1 && !running) rows.add(Tracker.Row.value("Flows needed", String.valueOf(plan.size()), Ui.GOLD));
    }
}
