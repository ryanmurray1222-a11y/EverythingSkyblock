package dev.everythingsb.features.dungeon;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import java.util.*;

/**
 * Works out which room you're in. A room is the tiles whose walls run on into each other. To tell rooms apart, 49 columns of
 * blocks are sampled from every tile and compared with the rooms in the Book. Only ever looks at the room you're standing in.
 */
final class Scanner {
    /** Middle of the first tile. Tiles are 32 blocks apart, six by six. */
    static final int START = -185;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    /** Things that open, get picked up or get switched during a run. */
    private static final Set<String> MOVING = Set.of("air", "cave_air", "void_air", "chest", "trapped_chest", "lever", "water", "lava", "redstone_wire", "redstone_torch",
            "player_head", "player_wall_head", "skeleton_skull", "wither_skeleton_skull", "stone_button", "torch", "wall_torch", "fire", "barrier");

    private final Map<Long, Room> known = new HashMap<>();
    private int ticks, tries;
    private long trying;
    Room current;
    /** The tile you're on if it's a room by itself with one way in, like every puzzle. */
    Board board;
    String problem = "";

    static int tile(double at) { return Math.floorDiv((int) Math.floor(at) - START + 16, 32); }
    static int middle(int tile) { return START + tile * 32; }
    private static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xFFFFFFFFL); }

    static boolean outside(Minecraft mc) {
        int x = tile(mc.player.getX()), z = tile(mc.player.getZ());
        return x < 0 || z < 0 || x > 5 || z > 5;
    }

    void reset() { known.clear(); current = null; board = null; problem = ""; trying = 0; }

    void tick(Minecraft mc) {
        if (outside(mc)) { current = null; board = null; problem = ""; return; }
        int x = middle(tile(mc.player.getX())), z = middle(tile(mc.player.getZ()));
        if (board != null && (board.cx != x || board.cz != z)) board = null;
        Room room = known.get(key(x, z));
        if (room != null || current != null && !current.cells().contains(key(x, z))) current = room;
        if (trying != key(x, z)) { trying = key(x, z); tries = 0; }
        if (room != null && board != null || ++ticks % 10 != 0 || tries > 30) return;
        List<int[]> tiles = tiles(x, z);
        if (tiles == null) { problem = "waiting for the room to load"; return; }
        tries++;
        if (tiles.size() == 1 && board == null) board = board(x, z);
        if (room != null) return;
        Room found = name(tiles);
        problem = found == null ? "room not recognised yet" : "";
        if (found == null) return;
        found.cells().forEach(c -> known.put(c, found));
        current = found;
    }

    private static boolean loaded(int x, int z) { return Minecraft.getInstance().level.getChunkSource().hasChunk(x >> 4, z >> 4); }

    /** Every tile of this room, or null if part of it isn't loaded. */
    private static List<int[]> tiles(int x, int z) {
        List<int[]> out = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        Deque<int[]> todo = new ArrayDeque<>(List.of(new int[] {x, z}));
        while (!todo.isEmpty()) {
            int[] t = todo.poll();
            if (!seen.add(key(t[0], t[1]))) continue;
            for (int[] c : new int[][] {{-15, -15}, {15, -15}, {-15, 15}, {15, 15}, {0, 0}}) if (!loaded(t[0] + c[0], t[1] + c[1])) return null;
            out.add(t);
            for (int[] s : SIDES) {
                int nx = t[0] + s[0] * 32, nz = t[1] + s[1] * 32;
                if (tile(nx) < 0 || tile(nz) < 0 || tile(nx) > 5 || tile(nz) > 5) continue;
                // separate rooms have empty space between them, except at a door in the middle
                int gx = t[0] + s[0] * 16, gz = t[1] + s[1] * 16;
                if (!loaded(gx, gz)) return null;
                if (filled(gx + s[1] * 10, gz + s[0] * 10) && filled(gx - s[1] * 10, gz - s[0] * 10)) todo.add(new int[] {nx, nz});
            }
        }
        return out;
    }

    private static boolean filled(int x, int z) {
        for (int y = 20; y <= 150; y++) if (!Room.air(new BlockPos(x, y, z))) return true;
        return false;
    }

    private static Board board(int x, int z) {
        int[] door = null;
        for (int[] s : SIDES) {
            if (!filled(x + s[0] * 16, z + s[1] * 16)) continue;
            if (door != null) return null;
            door = s;
        }
        return door == null ? null : new Board(x, z, -door[0], -door[1]);
    }

    private Room name(List<int[]> tiles) {
        Set<Long> cells = new LinkedHashSet<>();
        tiles.forEach(t -> cells.add(key(t[0], t[1])));
        Room marked = marker(tiles, cells);
        if (marked != null) {
            int[] columns = columns(marked, tiles);
            Book.Entry e = Book.find(columns);
            return new Room(e != null ? e : Book.add(columns, tiles.size()), marked.x(), marked.z(), marked.turn(), cells);
        }
        // no marker: try it turned every way
        Room first = null;
        for (Room.Turn turn : Room.Turn.values()) {
            Room r = new Room(null, tiles.getFirst()[0] + turn.dx, tiles.getFirst()[1] + turn.dz, turn, cells);
            Book.Entry e = Book.find(columns(r, tiles));
            if (e != null) return new Room(e, r.x(), r.z(), turn, cells);
            if (first == null) first = r;
        }
        if (tries < 10) return null;
        return new Room(Book.add(columns(first, tiles), tiles.size()), first.x(), first.z(), first.turn(), cells);
    }

    /** One corner of the roof is blue terracotta, which shows how the room is turned. */
    private static Room marker(List<int[]> tiles, Set<Long> cells) {
        for (Room.Turn turn : Room.Turn.values()) for (int[] t : tiles) {
            int x = t[0] + turn.dx, z = t[1] + turn.dz, y = 160;
            while (y > 20 && Room.air(new BlockPos(x, y, z))) y--;
            if (!Room.block(new BlockPos(x, y, z)).equals("blue_terracotta")) continue;
            // a corner of the whole room, not of a tile inside it
            if (cells.contains(key(t[0] + Integer.signum(turn.dx) * 32, t[1])) || cells.contains(key(t[0], t[1] + Integer.signum(turn.dz) * 32))) continue;
            return new Room(null, x, z, turn, cells);
        }
        return null;
    }

    private static int[] columns(Room room, List<int[]> tiles) {
        // the same order however the room is turned
        List<BlockPos> middles = new ArrayList<>();
        for (int[] t : tiles) middles.add(room.local(new BlockPos(t[0], 0, t[1])));
        middles.sort(Comparator.comparingInt((BlockPos p) -> p.getX()).thenComparingInt(p -> p.getZ()));
        int[] out = new int[tiles.size() * 49];
        int i = 0;
        for (BlockPos m : middles) for (int a = -12; a <= 12; a += 4) for (int b = -12; b <= 12; b += 4) out[i++] = column(room.world(m.getX() + a, 0, m.getZ() + b));
        return out;
    }

    private static int column(BlockPos p) {
        int out = 0;
        for (int y = 20; y <= 150; y++) {
            String block = Room.block(new BlockPos(p.getX(), y, p.getZ()));
            if (!MOVING.contains(block)) out = out * 31 + block.hashCode() * 17 + y;
        }
        return out;
    }
}
