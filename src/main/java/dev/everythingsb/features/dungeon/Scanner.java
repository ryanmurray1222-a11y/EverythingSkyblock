package dev.everythingsb.features.dungeon;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import java.util.*;

/**
 * Works out which room you're in from the column of blocks at its middle. Only ever looks at the tile you're standing in
 * and the rest of the same room. The fingerprint has to match the one Odin and Secret Routes use, block for block.
 */
final class Scanner {
    /** Middle of the first tile. Tiles are 32 blocks apart. */
    static final int START = -185;
    private static final int[][] SIDES = {{32, 0}, {-32, 0}, {0, 32}, {0, -32}};

    private final Map<Integer, JsonObject> byCore = new HashMap<>();
    private final Map<Long, Room> known = new HashMap<>();
    private int loaded = -1, ticks;
    Room current;
    String problem = "";

    static int tile(double at) { return Math.floorDiv((int) Math.floor(at) - START + 16, 32); }
    static int middle(int tile) { return START + tile * 32; }
    private static long key(int x, int z) { return ((long) x << 32) ^ (z & 0xFFFFFFFFL); }

    void reset() { known.clear(); current = null; }

    void tick(Minecraft mc) {
        var rooms = Data.array("rooms");
        if (rooms.size() != loaded) {
            loaded = rooms.size();
            byCore.clear();
            for (JsonElement e : rooms) if (e.getAsJsonObject().has("cores"))
                for (JsonElement core : e.getAsJsonObject().getAsJsonArray("cores")) byCore.put(core.getAsInt(), e.getAsJsonObject());
        }
        int x = middle(tile(mc.player.getX())), z = middle(tile(mc.player.getZ()));
        Room room = known.get(key(x, z));
        if (room != null || current != null && !current.cells().contains(key(x, z))) current = room;
        if (room != null || ++ticks % 5 != 0) return;
        int top = top(x, z), core = top == 0 ? 0 : core(x, z, top);
        JsonObject data = byCore.get(core);
        problem = loaded == 0 ? "room list not loaded" : data == null ? "unknown room " + core : "";
        if (data == null) return;
        Set<Integer> cores = new HashSet<>();
        data.getAsJsonArray("cores").forEach(c -> cores.add(c.getAsInt()));
        Set<Long> cells = new LinkedHashSet<>();
        List<int[]> tiles = new ArrayList<>();
        Deque<int[]> todo = new ArrayDeque<>(List.of(new int[] {x, z}));
        while (!todo.isEmpty()) {
            int[] t = todo.poll();
            if (cells.contains(key(t[0], t[1])) || core(t[0], t[1], top) == 0 || !cores.contains(core(t[0], t[1], top))) continue;
            cells.add(key(t[0], t[1]));
            tiles.add(t);
            for (int[] s : SIDES) todo.add(new int[] {t[0] + s[0], t[1] + s[1]});
        }
        String name = data.get("name").getAsString();
        Room found = turn(data, name, tiles, cells, top);
        if (found == null) { problem = name + " has no corner marker yet"; return; }
        cells.forEach(c -> known.put(c, found));
        current = found;
    }

    /** One corner of the roof is blue terracotta, which shows how the room is turned. */
    private static Room turn(JsonObject data, String name, List<int[]> tiles, Set<Long> cells, int top) {
        int secrets = data.has("secrets") ? data.get("secrets").getAsInt() : 0;
        String type = data.has("type") ? data.get("type").getAsString() : "NORMAL";
        for (Room.Turn turn : Room.Turn.values()) for (int[] t : tiles) {
            BlockPos corner = new BlockPos(t[0] + turn.dx, top, t[1] + turn.dz);
            if (!Room.block(corner).equals("blue_terracotta")) continue;
            boolean edge = true;
            if (tiles.size() > 1) for (int[] s : SIDES) {
                String beside = Room.block(new BlockPos(corner.getX() + s[0] / 32, top, corner.getZ() + s[1] / 32));
                if (!beside.equals("air") && !beside.equals("blue_terracotta")) edge = false;
            }
            if (edge) return new Room(name, type, secrets, corner.getX(), corner.getZ(), turn, cells);
        }
        return name.startsWith("Fairy") || name.startsWith("Entrance") || name.startsWith("Blood")
                ? new Room(name, type, secrets, tiles.getFirst()[0] - 15, tiles.getFirst()[1] - 15, Room.Turn.SOUTH, cells) : null;
    }

    private static int top(int x, int z) {
        for (int y = 160; y >= 12; y--) {
            BlockPos p = new BlockPos(x, y, z);
            if (!Room.air(p)) return Room.block(p).equals("gold_block") ? y - 1 : y;
        }
        return 0;
    }

    private static int core(int x, int z, int top) {
        int height = Math.clamp(top, 11, 140), bedrock = 0;
        StringBuilder out = new StringBuilder(4000);
        out.repeat('0', 140 - height);
        for (int y = height; y >= 12; y--) {
            String raw = Room.raw(new BlockPos(x, y, z));
            if (raw.equals("Block{minecraft:air}") && bedrock >= 2 && y < 69) {
                out.repeat('0', y - 11);
                break;
            }
            if (raw.equals("Block{minecraft:bedrock}")) bedrock++;
            else {
                bedrock = 0;
                if (raw.equals("Block{minecraft:oak_planks}") || raw.equals("Block{minecraft:trapped_chest}") || raw.equals("Block{minecraft:chest}")) continue;
            }
            out.append(raw);
        }
        return out.toString().hashCode();
    }
}
