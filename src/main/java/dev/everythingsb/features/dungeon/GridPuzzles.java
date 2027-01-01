package dev.everythingsb.features.dungeon;

import com.google.gson.JsonElement;
import dev.everythingsb.core.Tracker;
import dev.everythingsb.core.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Puzzles on a board: ice fill, ice path, boulder and the water board. */
final class GridPuzzles {
    static List<Puzzle> all() { return List.of(new IceFill(), new IcePath(), new Boulder(), new Water()); }

    static final class IceFill extends Puzzle {
        /** Near left corner of each board, and its size. */
        private static final int[][] BOARDS = {{16, 70, 9, 3}, {17, 71, 16, 5}, {18, 72, 25, 7}};
        private final boolean[][][] seen = new boolean[3][][];
        private final List<List<int[]>> paths = new ArrayList<>(List.of(List.of(), List.of(), List.of()));

        @Override List<String> rooms() { return List.of("Ice-Path"); }
        @Override void reset() { Arrays.fill(seen, null); for (int i = 0; i < 3; i++) paths.set(i, List.of()); }

        @Override
        void tick(Minecraft mc, Room room) {
            for (int i = 0; i < 3; i++) {
                int[] b = BOARDS[i];
                boolean[][] now = new boolean[b[3]][b[3]];
                boolean ready = true;
                for (int row = 0; row < b[3]; row++) for (int col = 0; col < b[3]; col++) {
                    if (Room.air(room.world(b[0] - col, b[1] - 1, b[2] - row))) ready = false;
                    now[row][col] = !Room.air(room.world(b[0] - col, b[1], b[2] - row));
                }
                if (!ready || Arrays.deepEquals(now, seen[i])) continue;
                seen[i] = now;
                int board = i;
                CompletableFuture.supplyAsync(() -> fill(now)).thenAccept(path -> paths.set(board, path));
            }
        }

        /** A walk over every free square, from the middle of the last row to the middle of the first. */
        static List<int[]> fill(boolean[][] wall) {
            int n = wall.length, free = 0;
            for (boolean[] r : wall) for (boolean w : r) if (!w) free++;
            List<int[]> path = new ArrayList<>();
            boolean[][] been = new boolean[n][n];
            path.add(new int[] {n - 1, n / 2});
            been[n - 1][n / 2] = true;
            return walk(wall, been, path, free, new int[] {2_000_000}) ? path : List.of();
        }

        private static boolean walk(boolean[][] wall, boolean[][] been, List<int[]> path, int free, int[] budget) {
            int n = wall.length, r = path.getLast()[0], c = path.getLast()[1];
            if (path.size() == free) return r == 0 && c == n / 2;
            if (r == 0 && c == n / 2 || budget[0]-- <= 0) return false;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int a = r + d[0], b = c + d[1];
                if (a < 0 || b < 0 || a >= n || b >= n || wall[a][b] || been[a][b]) continue;
                been[a][b] = true;
                path.add(new int[] {a, b});
                if (walk(wall, been, path, free, budget)) return true;
                path.removeLast();
                been[a][b] = false;
            }
            return false;
        }

        @Override
        void draw(Room room, float partial) {
            for (int i = 0; i < 3; i++) {
                List<Vec3> line = new ArrayList<>();
                for (int[] p : paths.get(i)) line.add(room.middle(BOARDS[i][0] - p[1], BOARDS[i][1], BOARDS[i][2] - p[0]).add(0, -0.4, 0));
                Draw.path(line, Ui.GREEN, 5);
            }
        }
    }

    static final class IcePath extends Puzzle {
        private List<int[]> path = List.of();
        private BlockPos last;

        @Override List<String> rooms() { return List.of("Ice-Silverfish-Room"); }
        @Override void reset() { path = List.of(); last = null; }

        @Override
        void tick(Minecraft mc, Room room) {
            for (Entity e : mc.level.entitiesForRendering()) {
                if (!e.getClass().getSimpleName().equals("Silverfish") || e.distanceTo(mc.player) > 40) continue;
                BlockPos p = room.local(Room.at(e));
                if (p.equals(last)) return;
                int row = 24 - p.getZ(), col = 23 - p.getX();
                if (row < 0 || col < 0 || row > 16 || col > 16) return;
                boolean[][] wall = new boolean[17][17];
                for (int r = 0; r < 17; r++) for (int c = 0; c < 17; c++) wall[r][c] = !Room.air(room.world(23 - c, 67, 24 - r));
                last = p;
                path = slide(wall, row, col);
                return;
            }
        }

        /** Fewest pushes to the exit in the middle of the first row. It slides until something stops it. */
        static List<int[]> slide(boolean[][] wall, int row, int col) {
            Map<Integer, Integer> from = new HashMap<>();
            Deque<Integer> todo = new ArrayDeque<>(List.of(row * 17 + col));
            from.put(row * 17 + col, -1);
            while (!todo.isEmpty()) {
                int at = todo.poll(), r = at / 17, c = at % 17;
                if (r == 0 && c >= 7 && c <= 9) {
                    LinkedList<int[]> out = new LinkedList<>();
                    for (int p = at; p >= 0; p = from.get(p)) out.addFirst(new int[] {p / 17, p % 17});
                    return out;
                }
                for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int a = r, b = c;
                    while (a + d[0] >= 0 && a + d[0] < 17 && b + d[1] >= 0 && b + d[1] < 17 && !wall[a + d[0]][b + d[1]]) { a += d[0]; b += d[1]; }
                    if (from.putIfAbsent(a * 17 + b, at) == null) todo.add(a * 17 + b);
                }
            }
            return List.of();
        }

        @Override
        void draw(Room room, float partial) {
            List<Vec3> line = new ArrayList<>();
            for (int[] p : path) line.add(room.middle(23 - p[1], 67, 24 - p[0]));
            Draw.path(line, Ui.GREEN, 5);
        }
        @Override void rows(List<Tracker.Row> rows) { if (path.size() > 1) rows.add(Tracker.Row.value("Pushes left", String.valueOf(path.size() - 1), Ui.GREEN)); }
    }

    static final class Boulder extends Puzzle {
        private long seen = -1;
        private List<int[]> path = List.of();
        private BlockPos button;

        @Override List<String> rooms() { return List.of("Boxes-Room"); }
        @Override void reset() { seen = -1; path = List.of(); button = null; }

        @Override
        void tick(Minecraft mc, Room room) {
            long boxes = 0;
            for (int r = 0; r < 7; r++) for (int c = 0; c < 7; c++) {
                String b = Room.block(room.world(24 - 3 * c, 65, 24 - 3 * r));
                if (b.equals("birch_planks") || b.equals("jungle_planks")) boxes |= 1L << r * 7 + c;
            }
            if (boxes != seen) {
                seen = boxes;
                long board = boxes;
                CompletableFuture.supplyAsync(() -> solve(board)).thenAccept(p -> path = p);
            }
            button = null;
            List<int[]> now = path;
            for (int i = 1; i < now.size() && button == null; i++) for (int s = 0; s <= 3 && button == null; s++) {
                int[] a = now.get(i - 1), b = now.get(i);
                BlockPos p = room.world(24 - 3 * a[1] - (b[1] - a[1]) * s, 65, 24 - 3 * a[0] - (b[0] - a[0]) * s);
                if (Room.block(p).equals("stone_button")) button = p;
            }
        }

        /** Cheapest way from the near row to the far one. Pushing a box costs more than walking. */
        static List<int[]> solve(long start) {
            record State(long boxes, int at) {}
            record Node(State state, Node from, int cost) {}
            PriorityQueue<Node> todo = new PriorityQueue<>(Comparator.comparingInt((Node n) -> n.cost() + n.state().at() / 7));
            Set<State> done = new HashSet<>();
            for (int c = 0; c < 7; c++) if ((start >> 42 + c & 1) == 0) todo.add(new Node(new State(start, 42 + c), null, Math.abs(c - 3) == 0 ? 0 : 1));
            while (!todo.isEmpty() && done.size() < 200_000) {
                Node n = todo.poll();
                if (!done.add(n.state())) continue;
                int r = n.state().at() / 7, c = n.state().at() % 7;
                if (r == 0) {
                    LinkedList<int[]> out = new LinkedList<>();
                    for (Node p = n; p != null; p = p.from()) out.addFirst(new int[] {p.state().at() / 7, p.state().at() % 7});
                    return out;
                }
                for (int[] d : new int[][] {{-1, 0}, {0, -1}, {0, 1}, {1, 0}}) {
                    int a = r + d[0], b = c + d[1], a2 = a + d[0], b2 = b + d[1];
                    if (a < 0 || b < 0 || a > 6 || b > 6) continue;
                    long boxes = n.state().boxes();
                    boolean push = (boxes >> a * 7 + b & 1) == 1;
                    if (push) {
                        if (a2 < 0 || b2 < 0 || a2 > 6 || b2 > 6 || (boxes >> a2 * 7 + b2 & 1) == 1) continue;
                        boxes = boxes & ~(1L << a * 7 + b) | 1L << a2 * 7 + b2;
                    }
                    todo.add(new Node(new State(boxes, a * 7 + b), n, n.cost() + (push ? 3 : 1)));
                }
            }
            return List.of();
        }

        @Override
        void draw(Room room, float partial) {
            List<Vec3> line = new ArrayList<>();
            for (int[] p : path) line.add(room.middle(24 - 3 * p[1], 64, 24 - 3 * p[0]));
            Draw.path(line, Ui.GOLD, 5);
            if (button != null) { Draw.box(button, Ui.GREEN); Draw.label("Click", button, 0, Ui.GREEN); }
        }
    }

    /** Opens all three doors with one flow. The timings come from Skyblocker. */
    static final class Water extends Puzzle {
        private static final Map<String, int[]> LEVERS = new LinkedHashMap<>();
        /** A block that's there at the start of each of the four boards, seen from the water's entrance. Gone means the lever was used. */
        private static final Map<String, int[][]> FIRST = Map.of(
                "coal", new int[][] {{0, -2, 0}, {2, -1, 1}, null, {5, -1, 0}}, "gold", new int[][] {{1, -1, 0}, {3, -2, 0}, {-4, -1, 1}, {1, 0, 0}},
                "quartz", new int[][] {{1, -4, 1}, {-1, 0, 0}, {1, 0, 0}, {-1, 0, 1}}, "diamond", new int[][] {{0, -5, 1}, {-2, -1, 0}, {-1, 0, 1}, {-3, -4, 1}},
                "emerald", new int[][] {{-1, -10, 1}, {1, 0, 1}, {-6, 0, 0}, {1, -4, 0}}, "terracotta", new int[][] {{-1, -1, 1}, {0, -3, 1}, null, {-4, -5, 1}});
        static {
            LEVERS.put("coal", new int[] {20, 61, 10}); LEVERS.put("gold", new int[] {20, 61, 15}); LEVERS.put("quartz", new int[] {20, 61, 20});
            LEVERS.put("diamond", new int[] {10, 61, 20}); LEVERS.put("emerald", new int[] {10, 61, 15}); LEVERS.put("terracotta", new int[] {10, 61, 10});
            LEVERS.put("water", new int[] {15, 60, 5});
        }

        private Map<String, List<Double>> left = Map.of();
        private long started;
        private String problem = "";

        @Override List<String> rooms() { return List.of("Water Puzzle"); }
        @Override void reset() { left = Map.of(); started = 0; problem = ""; }

        private static String material(String lever) { return lever.equals("terracotta") ? "terracotta" : lever + "_block"; }

        /** 1 to 4, told apart by the two blocks beside the entrance. */
        private static int board(Room room) {
            Set<String> near = new HashSet<>();
            for (int x = 14; x <= 16; x++) for (int y = 77; y <= 78; y++) for (int z = 26; z <= 27; z++) near.add(room.block(x, y, z));
            boolean gold = near.contains("gold_block"), quartz = near.contains("quartz_block");
            return gold && near.contains("terracotta") ? 1 : near.contains("emerald_block") && quartz ? 2 : quartz && near.contains("diamond_block") ? 3 : gold && quartz ? 4 : 0;
        }

        @Override
        void tick(Minecraft mc, Room room) {
            if (!left.isEmpty()) return;
            int board = board(room);
            StringBuilder doors = new StringBuilder();
            for (int i = 0; i < 5; i++) if (!Room.air(room.world(15, 57, 19 - i))) doors.append(i);
            var all = Data.object("water");
            if (doors.isEmpty()) { problem = ""; return; }
            for (int x = 6; x <= 24; x++) for (int y = 58; y <= 81; y++) if (room.block(x, y, 26).equals("water")) { problem = "Wait for the water to drain"; return; }
            problem = board == 0 ? "Board not recognised" : all.size() == 0 ? "Timings not downloaded" : doors.length() != 3 ? "Needs exactly three closed doors" : "";
            if (!problem.isEmpty()) return;
            var times = all.getAsJsonObject(String.valueOf(board)).getAsJsonObject(doors.toString());
            Map<String, List<Double>> plan = new LinkedHashMap<>();
            for (String lever : LEVERS.keySet()) {
                List<Double> list = new ArrayList<>();
                if (times.has(lever)) for (JsonElement t : times.getAsJsonArray(lever)) list.add(t.getAsDouble());
                int[] first = lever.equals("water") ? null : FIRST.get(lever)[board - 1];
                // a lever that's already flipped has to go back first
                if (first != null && !room.block(15 + first[0], 78 + first[1], 26 + first[2]).equals(material(lever))) {
                    if (!list.isEmpty() && list.getFirst() == 0) list.removeFirst();
                    else list.addFirst(0.0);
                }
                plan.put(lever, list);
            }
            left = plan;
        }

        @Override
        void clicked(Room room, BlockPos at) {
            LEVERS.forEach((lever, p) -> {
                if (!room.world(p[0], p[1], p[2]).equals(at)) return;
                if (lever.equals("water") && started == 0) started = System.currentTimeMillis();
                if (left.containsKey(lever) && !left.get(lever).isEmpty()) left.get(lever).removeFirst();
            });
        }

        private double now() { return started == 0 ? 0 : (System.currentTimeMillis() - started) / 1000.0; }

        /** The lever to use next. Water goes last of the ones at the start. */
        private String next() {
            return left.entrySet().stream().filter(e -> !e.getValue().isEmpty())
                    .min(Comparator.comparingDouble(e -> e.getValue().getFirst() + (e.getKey().equals("water") ? 0.01 : 0))).map(Map.Entry::getKey).orElse(null);
        }

        @Override
        void draw(Room room, float partial) {
            String next = next();
            if (next == null) return;
            int[] n = LEVERS.get(next);
            Draw.pointer(room.middle(n[0], n[1], n[2]), Ui.GREEN, partial);
            left.forEach((lever, times) -> {
                int[] p = LEVERS.get(lever);
                BlockPos at = room.world(p[0], p[1], p[2]);
                for (int i = 0; i < times.size(); i++) {
                    double wait = times.get(i) - now();
                    Draw.label(wait <= 0.05 ? "CLICK" : String.format("%.1fs", wait), at, i, wait <= 0.05 ? Ui.GREEN : Ui.GOLD);
                }
                if (lever.equals(next)) Draw.box(at, Ui.GREEN);
            });
        }

        @Override
        void rows(List<Tracker.Row> rows) {
            if (!problem.isEmpty()) rows.add(Tracker.Row.tip(problem));
            String next = next();
            if (next != null) rows.add(Tracker.Row.value("Next lever", next, Ui.GREEN));
        }
    }
}
