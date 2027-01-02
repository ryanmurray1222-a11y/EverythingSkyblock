package dev.everythingsb.features.dungeon;

import java.util.*;

/** Water running down a flat board, by the game's own rules, and the levers that send it where it should go. */
final class Flow {
    final int width, height;
    /** Always solid, by [column][row]. Row 0 is the top. */
    final boolean[][] wall;
    /** Which lever moves the block here, or -1, and whether it's in the way right now. */
    final int[][] lever;
    final boolean[][] out;
    /** Which door each square at the bottom belongs to, or -1. */
    final int[][] hole;
    int from;

    Flow(int width, int height) {
        this.width = width; this.height = height;
        wall = new boolean[width][height];
        out = new boolean[width][height];
        lever = new int[width][height];
        hole = new int[width][height];
        for (int[] c : lever) Arrays.fill(c, -1);
        for (int[] c : hole) Arrays.fill(c, -1);
    }

    private boolean open(int x, int y, int flips) {
        if (x < 0 || x >= width || y < 0 || y >= height || wall[x][y]) return false;
        return lever[x][y] < 0 ? true : out[x][y] == ((flips >> lever[x][y] & 1) == 1);
    }

    /** Water only looks this far for somewhere to fall. */
    private static final int LOOK = 4, NOWHERE = 1000;

    private int drop(int x, int y, int side, int flips) {
        for (int i = 1; i <= LOOK + 1; i++) {
            if (!open(x + side * i, y, flips)) return NOWHERE;
            if (y + 1 >= height || open(x + side * i, y + 1, flips)) return i;
        }
        return NOWHERE;
    }

    /** Doors the water reaches with these levers flipped, one bit each. */
    int reach(int flips) {
        int[][] depth = new int[width][height];
        int doors = 0;
        if (!open(from, 0, flips)) return 0;
        Deque<int[]> todo = new ArrayDeque<>();
        depth[from][0] = 8;
        todo.add(new int[] {from, 0});
        while (!todo.isEmpty()) {
            int[] at = todo.poll();
            int x = at[0], y = at[1], now = depth[x][y];
            if (hole[x][y] >= 0) doors |= 1 << hole[x][y];
            if (open(x, y + 1, flips)) {
                // it falls and is full again
                if (depth[x][y + 1] < 8) { depth[x][y + 1] = 8; todo.add(new int[] {x, y + 1}); }
                continue;
            }
            if (y + 1 >= height || now <= 1) continue;
            int left = drop(x, y, -1, flips), right = drop(x, y, 1, flips);
            for (int side : new int[] {-1, 1}) {
                if ((side < 0 ? left : right) > Math.min(left, right) || !open(x + side, y, flips) || depth[x + side][y] >= now - 1) continue;
                depth[x + side][y] = now - 1;
                todo.add(new int[] {x + side, y});
            }
        }
        return doors;
    }

    /**
     * Levers to flip for each time the water is let in, so that every closed door is opened and none is left closed: water
     * opens a closed door and closes an open one. Empty if there's no way.
     */
    List<Integer> solve(int levers, int closed) {
        int all = 1 << levers;
        int[] reach = new int[all];
        for (int f = 0; f < all; f++) reach[f] = reach(f);
        // for each set of doors, the ways to reach it, fewest flips first
        List<Integer> order = new ArrayList<>();
        for (int f = 0; f < all; f++) if (reach[f] != 0) order.add(f);
        order.sort(Comparator.comparingInt(Integer::bitCount));
        for (int f : order) if (reach[f] == closed) return List.of(f);
        List<Integer> best = List.of();
        int cost = 1000;
        for (int a : order) for (int b : order) if ((reach[a] ^ reach[b]) == closed) {
            int now = Integer.bitCount(a) + Integer.bitCount(a ^ b);
            if (now < cost) { cost = now; best = List.of(a, b); }
        }
        if (!best.isEmpty()) return best;
        // three or more: the fewest goes from nothing opened to everything opened
        Map<Integer, List<Integer>> ways = new HashMap<>(Map.of(0, List.of()));
        Deque<Integer> todo = new ArrayDeque<>(List.of(0));
        while (!todo.isEmpty()) {
            int done = todo.poll();
            if (done == closed) return ways.get(done);
            for (int f : order) if (!ways.containsKey(done ^ reach[f])) {
                List<Integer> way = new ArrayList<>(ways.get(done));
                way.add(f);
                ways.put(done ^ reach[f], way);
                todo.add(done ^ reach[f]);
            }
        }
        return List.of();
    }
}
