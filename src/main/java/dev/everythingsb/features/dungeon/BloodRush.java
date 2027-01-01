package dev.everythingsb.features.dungeon;

import dev.everythingsb.core.Tracker;
import dev.everythingsb.core.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/**
 * A line from door to door towards the next wither door or the blood door. It only uses the map in your hotbar, so it never
 * shows a room that your team hasn't found.
 */
final class BloodRush {
    private static final int GREEN = 30, RED = 18, BLACK = 119;
    private final List<Vec3> line = new ArrayList<>();
    private String target = "";
    private Entity key;
    private boolean opened;

    void reset() { line.clear(); target = ""; key = null; opened = false; }

    /** The Watcher talks once the blood room is open. */
    void opened() { opened = true; line.clear(); target = ""; }

    void tick(Minecraft mc, Room room) {
        if (room != null && room.type().equals("BLOOD")) opened = true;
        key = null;
        if (opened) { line.clear(); return; }
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e.getCustomName() == null) continue;
            String n = e.getCustomName().getString().replaceAll("§.", "");
            if (n.equals("Wither Key") || n.equals("Blood Key")) key = e;
        }
        ItemStack held = mc.player.getInventory().getNonEquipmentItems().get(8);
        var id = held.get(DataComponents.MAP_ID);
        var map = id == null ? null : MapItem.getSavedData(id, mc.level);
        if (map == null) return;
        for (var d : map.getDecorations()) if (d.type().value().equals(MapDecorationTypes.FRAME.value())) {
            find(map.colors, (d.x() >> 1) + 64, (d.y() >> 1) + 64, Scanner.tile(mc.player.getX()), Scanner.tile(mc.player.getZ()));
            return;
        }
    }

    private static int color(byte[] map, int x, int y) { return x < 0 || y < 0 || x > 127 || y > 127 ? 0 : map[x + y * 128] & 255; }

    /** mx and my: your marker on the map. tx and tz: the tile you're on in the world. */
    void find(byte[] map, int mx, int my, int tx, int tz) {
        line.clear();
        target = "";
        // the entrance is the green square, and every room on the map is as big as it
        int size = 0, ex = 0, ey = 0;
        for (int y = 0; y < 128 && size == 0; y++) for (int x = 0; x < 128; x++) {
            if (color(map, x, y) != GREEN) continue;
            int n = 0;
            while (color(map, x + n, y) == GREEN) n++;
            if (n >= 10) { size = n; ex = x; ey = y; break; }
        }
        if (size == 0) return;
        int step = size + 4, ox = ex % step, oy = ey % step;
        int sx = Math.floorDiv(mx + 2 - ox, step), sy = Math.floorDiv(my + 2 - oy, step);
        int offX = tx - sx, offZ = tz - sy;
        int[] from = new int[64];
        Arrays.fill(from, -1);
        if (sx < 0 || sy < 0 || sx > 7 || sy > 7) return;
        Deque<Integer> todo = new ArrayDeque<>(List.of(sx + sy * 8));
        from[sx + sy * 8] = sx + sy * 8;
        int end = -1, beyond = -1;
        while (!todo.isEmpty()) {
            int c = todo.poll(), cx = c % 8, cy = c / 8;
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nx = cx + d[0], ny = cy + d[1], n = nx + ny * 8;
                if (nx < 0 || ny < 0 || nx > 7 || ny > 7 || from[n] >= 0) continue;
                // the gap between two rooms has a door in the middle, or is filled if they're the same room
                int gx = ox + Math.min(cx, nx) * step + (d[0] != 0 ? size + 1 : size / 2), gy = oy + Math.min(cy, ny) * step + (d[1] != 0 ? size + 1 : size / 2);
                int door = color(map, gx, gy);
                if (door == 0) continue;
                // wither doors stay black on the map for a moment after they're open, so look at the door itself too
                if ((door == BLACK || door == RED && color(map, ox + cx * step + size / 2, oy + cy * step + size / 2) != RED) && shut(cx + offX, cy + offZ, nx + offX, ny + offZ)) {
                    if (end < 0 || door == RED) { end = c; beyond = n; target = door == RED ? "Blood door" : "Wither door"; }
                    continue;
                }
                from[n] = c;
                todo.add(n);
            }
        }
        if (end < 0) return;
        List<Integer> cells = new ArrayList<>(List.of(beyond));
        for (int c = end; ; c = from[c]) {
            cells.addFirst(c);
            if (from[c] == c) break;
        }
        for (int i = 1; i < cells.size(); i++) {
            int a = cells.get(i - 1), b = cells.get(i);
            line.add(new Vec3((Scanner.middle(a % 8 + offX) + Scanner.middle(b % 8 + offX)) / 2.0 + 0.5, 70.5,
                    (Scanner.middle(a / 8 + offZ) + Scanner.middle(b / 8 + offZ)) / 2.0 + 0.5));
        }
    }

    private static boolean shut(int ax, int az, int bx, int bz) {
        BlockPos p = new BlockPos(Math.floorDiv(Scanner.middle(ax) + Scanner.middle(bx), 2), 70, Math.floorDiv(Scanner.middle(az) + Scanner.middle(bz), 2));
        var level = Minecraft.getInstance().level;
        return !level.getChunkSource().hasChunk(p.getX() >> 4, p.getZ() >> 4) || !Room.air(p);
    }

    void draw(float partial) {
        if (key != null) Draw.pointer(key.getPosition(partial).add(0, 1.5, 0), Ui.GOLD, partial);
        if (line.isEmpty()) return;
        Draw.pointer(line.getFirst(), Ui.RED, partial);
        Draw.path(line, Ui.RED, 5);
    }

    void rows(List<Tracker.Row> rows) {
        if (key != null) rows.add(Tracker.Row.value("Key", "on the ground", Ui.GOLD));
        if (!target.isEmpty()) rows.add(Tracker.Row.value("Blood rush", target + ", " + line.size() + (line.size() == 1 ? " door" : " doors"), Ui.RED));
    }

    List<Vec3> points() { return line; }
}
