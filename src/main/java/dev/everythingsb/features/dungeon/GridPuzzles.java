package dev.everythingsb.features.dungeon;

import dev.everythingsb.core.Tracker;
import dev.everythingsb.core.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Puzzles on a board: ice fill, ice path and boulder. */
final class GridPuzzles {
    static List<Puzzle> all() { return List.of(new IceFill(), new IcePath(), new Boulder(), new Water()); }

    static final class IceFill extends Puzzle {
        private record Ice(int right, int y, int ahead, int size) {}
        /** The three boards, from the door on. right and ahead are the corner nearest the door. */
        private List<Ice> boards = List.of();
        private final boolean[][][] seen = new boolean[3][][];
        private final List<List<int[]>> paths = new ArrayList<>(List.of(List.of(), List.of(), List.of()));

        @Override String name() { return "Ice Fill"; }
        @Override
        boolean here(Minecraft mc, Board room) {
            List<Ice> found = new ArrayList<>();
            for (List<BlockPos> patch : patches(room.find("ice", "packed_ice", "blue_ice"))) {
                var right = patch.stream().mapToInt(room::right).summaryStatistics();
                var ahead = patch.stream().mapToInt(room::ahead).summaryStatistics();
                int size = right.getMax() - right.getMin() + 1;
                if (size == ahead.getMax() - ahead.getMin() + 1 && (size == 3 || size == 5 || size == 7)) found.add(new Ice(right.getMin(), patch.getFirst().getY() + 1, ahead.getMin(), size));
            }
            found.sort(Comparator.comparingInt(Ice::size));
            if (found.size() != 3 || found.get(0).size() != 3 || found.get(1).size() != 5 || found.get(2).size() != 7) return false;
            boards = found;
            return true;
        }

        /** Blocks that touch each other at the same height. */
        static List<List<BlockPos>> patches(List<BlockPos> all) {
            Set<BlockPos> left = new LinkedHashSet<>(all);
            List<List<BlockPos>> out = new ArrayList<>();
            while (!left.isEmpty()) {
                BlockPos first = left.iterator().next();
                left.remove(first);
                List<BlockPos> patch = new ArrayList<>(List.of(first));
                for (int i = 0; i < patch.size(); i++) for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    BlockPos p = new BlockPos(patch.get(i).getX() + d[0], first.getY(), patch.get(i).getZ() + d[1]);
                    if (left.remove(p)) patch.add(p);
                }
                out.add(patch);
            }
            return out;
        }
        @Override void reset() { boards = List.of(); Arrays.fill(seen, null); for (int i = 0; i < 3; i++) paths.set(i, List.of()); }

        @Override
        void tick(Minecraft mc, Board room) {
            for (int i = 0; i < boards.size(); i++) {
                Ice b = boards.get(i);
                int n = b.size();
                boolean[][] now = new boolean[n][n];
                boolean ready = true;
                for (int row = 0; row < n; row++) for (int col = 0; col < n; col++) {
                    BlockPos p = at(room, b, row, col);
                    if (Room.air(new BlockPos(p.getX(), p.getY() - 1, p.getZ()))) ready = false;
                    now[row][col] = !Room.air(p);
                }
                if (!ready || Arrays.deepEquals(now, seen[i])) continue;
                seen[i] = now;
                int board = i;
                CompletableFuture.supplyAsync(() -> fill(now)).thenAccept(path -> paths.set(board, path));
            }
        }

        private static BlockPos at(Board room, Ice b, int row, int col) { return room.at(b.right() + col, b.y(), b.ahead() + b.size() - 1 - row); }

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
        void draw(Board room, float partial) {
            for (int i = 0; i < boards.size(); i++) {
                List<Vec3> line = new ArrayList<>();
                for (int[] p : paths.get(i)) line.add(Room.center(at(room, boards.get(i), p[0], p[1])).add(0, -0.4, 0));
                Draw.path(line, Ui.GREEN, 5);
            }
        }
    }

    static final class IcePath extends Puzzle {
        private List<int[]> path = List.of();
        private BlockPos last;
        /** The corner nearest the door, of a field 17 by 17 that's centred left to right. */
        private int y, near = NONE;
        private static final int NONE = 99;

        @Override String name() { return "Ice Path"; }
        @Override
        boolean here(Minecraft mc, Board room) {
            List<Entity> fish = room.entities("Silverfish");
            if (fish.isEmpty()) return false;
            BlockPos p = Room.at(fish.getFirst());
            near = near(room, p);
            y = p.getY();
            return near != NONE;
        }
        @Override void reset() { path = List.of(); last = null; near = NONE; }

        /** Follows the open squares from the silverfish. The way out is narrow, so wide rows belong to the field. */
        private static int near(Board room, BlockPos fish) {
            Set<Integer> seen = new HashSet<>();
            Deque<int[]> todo = new ArrayDeque<>(List.of(new int[] {room.right(fish), room.ahead(fish)}));
            int low = NONE, high = -NONE;
            while (!todo.isEmpty()) {
                int[] p = todo.poll();
                if (Math.abs(p[0]) > 8 || Math.abs(p[1]) > 15 || !seen.add(p[0] * 100 + p[1]) || !Room.air(room.at(p[0], fish.getY(), p[1]))) continue;
                if (Math.abs(p[0]) > 2) { low = Math.min(low, p[1]); high = Math.max(high, p[1]); }
                for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) todo.add(new int[] {p[0] + d[0], p[1] + d[1]});
            }
            // a wall along one edge can hide a row, so the far edge counts too
            return high - low == 16 ? low : high - low == 15 || high - low == 14 ? high - 16 : NONE;
        }

        @Override
        void tick(Minecraft mc, Board room) {
            List<Entity> fish = room.entities("Silverfish");
            if (fish.isEmpty()) return;
            BlockPos p = Room.at(fish.getFirst());
            if (p.equals(last)) return;
            int row = near + 16 - room.ahead(p), col = room.right(p) + 8;
            if (row < 0 || col < 0 || row > 16 || col > 16) return;
            boolean[][] wall = new boolean[17][17];
            for (int r = 0; r < 17; r++) for (int c = 0; c < 17; c++) wall[r][c] = !Room.air(room.at(c - 8, y, near + 16 - r));
            last = p;
            path = slide(wall, row, col);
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
        void draw(Board room, float partial) {
            List<Vec3> line = new ArrayList<>();
            for (int[] p : path) line.add(room.middle(p[1] - 8, y, near + 16 - p[0]));
            Draw.path(line, Ui.GREEN, 5);
        }
        @Override void rows(List<Tracker.Row> rows) { if (path.size() > 1) rows.add(Tracker.Row.value("Pushes left", String.valueOf(path.size() - 1), Ui.GREEN)); }
    }

    static final class Boulder extends Puzzle {
        private long seen = -1;
        private List<int[]> path = List.of();
        private BlockPos button;
        private int y;

        @Override String name() { return "Boulder"; }
        /** Seven by seven squares around the middle of the room, three blocks apart. */
        private static BlockPos at(Board room, int y, int row, int col) { return room.at(3 * col - 9, y, 9 - 3 * row); }
        private static boolean box(BlockPos p) { String b = Room.block(p); return b.equals("birch_planks") || b.equals("jungle_planks"); }
        @Override
        boolean here(Minecraft mc, Board room) {
            int most = 0;
            for (int h = 60; h <= 75; h++) {
                int n = 0;
                for (int r = 0; r < 7; r++) for (int c = 0; c < 7; c++) if (box(at(room, h, r, c))) n++;
                if (n > most) { most = n; y = h; }
            }
            return most >= 8 && !room.find("stone_button").isEmpty();
        }
        @Override void reset() { seen = -1; path = List.of(); button = null; }

        @Override
        void tick(Minecraft mc, Board room) {
            long boxes = 0;
            for (int r = 0; r < 7; r++) for (int c = 0; c < 7; c++) {
                if (box(at(room, y, r, c))) boxes |= 1L << r * 7 + c;
            }
            if (boxes != seen) {
                seen = boxes;
                long board = boxes;
                CompletableFuture.supplyAsync(() -> solve(board)).thenAccept(p -> path = p);
            }
            button = null;
            List<int[]> now = path;
            for (int i = 1; i < now.size() && button == null; i++) {
                BlockPos a = at(room, y, now.get(i - 1)[0], now.get(i - 1)[1]), b = at(room, y, now.get(i)[0], now.get(i)[1]);
                for (int s = 0; s <= 3 && button == null; s++) for (int h = -1; h <= 1; h++) {
                    BlockPos p = new BlockPos(a.getX() + (b.getX() - a.getX()) / 3 * s, y + h, a.getZ() + (b.getZ() - a.getZ()) / 3 * s);
                    if (Room.block(p).equals("stone_button")) button = p;
                }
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
        void draw(Board room, float partial) {
            List<Vec3> line = new ArrayList<>();
            for (int[] p : path) line.add(Room.center(at(room, y, p[0], p[1])).add(0, -1, 0));
            Draw.path(line, Ui.GOLD, 5);
            if (button != null) { Draw.box(button, Ui.GREEN); Draw.label("Click", button, 0, Ui.GREEN); }
        }
    }
}
