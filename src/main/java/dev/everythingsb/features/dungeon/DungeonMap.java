package dev.everythingsb.features.dungeon;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapId;
import java.util.*;

/** The dungeon map from your hotbar, on screen. It shows exactly what that map shows, so only rooms your team has found. */
public class DungeonMap implements Module, Tracker {
    private record Mark(float x, float y, float turn, boolean me) {}
    /** x, y, x2, y2 and colour of each patch. */
    private List<int[]> patches = List.of();
    private List<Mark> marks = List.of();
    private MapId map;
    private int ticks, last;

    @Override public String id() { return "dungeonmap"; }
    @Override public String name() { return "Dungeon Map"; }

    @Override
    public void tick(Minecraft mc) {
        if (!Place.dungeon) return;
        if (++ticks % 4 != 0) return;
        // the map item leaves the last slot while a bow is charged, so remember which one it was
        MapId held = mc.player.getInventory().getNonEquipmentItems().get(8).get(DataComponents.MAP_ID);
        if (held != null) map = held;
        var data = map == null ? null : MapItem.getSavedData(map, mc.level);
        if (data == null) return;
        int now = Arrays.hashCode(data.colors);
        if (now != last) { last = now; patches = patches(data.colors); }
        List<Mark> out = new ArrayList<>();
        for (var d : data.getDecorations())
            out.add(new Mark(d.x() / 2f + 64, d.y() / 2f + 64, d.rot() * 22.5f, d.type().value().equals(MapDecorationTypes.FRAME.value())));
        marks = out;
    }

    /** Joins pixels of one colour into rectangles, so there's little to draw. */
    static List<int[]> patches(byte[] colors) {
        List<int[]> out = new ArrayList<>();
        boolean[] done = new boolean[colors.length];
        for (int y = 0; y < 128; y++) for (int x = 0; x < 128; x++) {
            int at = x + y * 128, c = colors[at] & 255;
            // the first four are see-through
            if (done[at] || c < 4) continue;
            int x2 = x, y2 = y + 1;
            while (x2 < 128 && !done[x2 + y * 128] && (colors[x2 + y * 128] & 255) == c) x2++;
            grow:
            for (; y2 < 128; y2++) for (int i = x; i < x2; i++) if (done[i + y2 * 128] || (colors[i + y2 * 128] & 255) != c) break grow;
            for (int j = y; j < y2; j++) Arrays.fill(done, x + j * 128, x2 + j * 128, true);
            out.add(new int[] {x, y, x2, y2, color(c)});
        }
        return out;
    }

    private static int color(int c) {
        return switch (c) {
            case 30 -> 0xFF1F9D3A;  // entrance, and the check mark of a finished room
            case 18 -> 0xFFD02A2A;  // blood, and failed puzzles
            case 63 -> 0xFF7A4A22;  // normal room
            case 66 -> 0xFFB05AD8;  // puzzle
            case 74 -> 0xFFE6D23A;  // miniboss
            case 82 -> 0xFFF58FC0;  // fairy
            case 62 -> 0xFFE0812C;  // trap
            case 85 -> 0xFF4A4F5A;  // not opened yet
            case 119 -> 0xFF0B0B0D; // wither door
            case 34 -> 0xFFFFFFFF;  // cleared
            default -> 0xFF000000 | MapColor.getColorFromPackedId(c);
        };
    }

    private void paint(GuiGraphicsExtractor g, Font f) {
        for (int[] p : patches) g.fill(p[0], p[1], p[2], p[3], p[4]);
        for (Mark m : marks) if (!m.me()) MapIcon.arrow(g, m.x(), m.y(), m.turn() + 180, Ui.BLUE, 1);
        // yourself last, so nobody covers you
        for (Mark m : marks) if (m.me()) MapIcon.arrow(g, m.x(), m.y(), Minecraft.getInstance().player.getYRot() + 180, Ui.GREEN, 1.2f);
        if (patches.isEmpty()) g.text(f, "Waiting for the map", 14, 60, Ui.DIM, true);
    }

    @Override public String trackerTitle() { return "Map"; }
    @Override public int accent() { return Ui.PURPLE; }
    @Override public Config.HudPos hudPos() { return Config.INSTANCE.dungeonMapHud; }
    @Override public boolean showing() { return Place.dungeon; }
    @Override public boolean activity() { return false; }
    @Override public boolean editable() { return !Place.area.contains("Crystal Hollows"); }
    @Override public boolean recent() { return false; }
    @Override public boolean paused() { return false; }
    @Override public void togglePause() {}
    @Override public void resetTracker() { patches = List.of(); marks = List.of(); map = null; last = 0; }
    @Override public List<Row> rows() { return List.of(Row.canvas(128, 128, this::paint)); }
}
