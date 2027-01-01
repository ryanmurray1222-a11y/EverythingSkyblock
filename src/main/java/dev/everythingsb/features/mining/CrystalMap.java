package dev.everythingsb.features.mining;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import java.util.*;

/** A map of the Crystal Hollows with you on it. Places like the Jungle Temple are marked once you've been there in this lobby. */
public class CrystalMap implements Module, Tracker {
    /** The hollows run from 202 to 823 both ways. */
    private static final int SIZE = 130, FROM = 202, LENGTH = 621;
    private static final Map<String, String> PLACES = new LinkedHashMap<>();
    static {
        String[][] all = {{"Jungle Temple", "Temple"}, {"Mines of Divan", "Divan"}, {"Goblin Queen's Den", "Queen"}, {"Lost Precursor City", "City"},
                {"Khazad-dûm", "Bal"}, {"Khazad-dum", "Bal"}, {"Fairy Grotto", "Fairy"}, {"Dragon's Lair", "Dragon"}};
        for (String[] p : all) PLACES.put(p[0], p[1]);
    }
    private final Map<String, int[]> found = new LinkedHashMap<>();
    private int ticks;

    @Override public String id() { return "crystalmap"; }
    @Override public String name() { return "Crystal Hollows Map"; }

    private static boolean here() { return Place.area.contains("Crystal Hollows"); }

    @Override
    public void tick(Minecraft mc) {
        if (!here() || ++ticks % 10 != 0) return;
        for (String line : Place.board) PLACES.forEach((name, label) -> {
            if (line.contains(name)) found.putIfAbsent(label, new int[] {(int) mc.player.getX(), (int) mc.player.getZ()});
        });
    }

    private static float spot(double at) { return (float) Math.clamp((at - FROM) / LENGTH * SIZE, 0, SIZE); }

    private static void area(GuiGraphicsExtractor g, Font f, String name, int x, int y, int color) {
        g.fill(x, y, x + 65, y + 65, color);
        g.pose().pushMatrix();
        g.pose().translate(x + 32.5f - f.width(name) * 0.35f, y + (y == 0 ? 8 : 50));
        g.pose().scale(0.7f, 0.7f);
        g.text(f, name, 0, 0, 0xFFE8ECF4, true);
        g.pose().popMatrix();
    }

    private void paint(GuiGraphicsExtractor g, Font f) {
        area(g, f, "Jungle", 0, 0, 0xFF3F6B35);
        area(g, f, "Mithril", 65, 0, 0xFF2F6F73);
        area(g, f, "Goblin", 0, 65, 0xFF8A5A2A);
        area(g, f, "Precursor", 65, 65, 0xFF3C4F8C);
        g.fill(64, 0, 66, SIZE, 0xFF11151E);
        g.fill(0, 64, SIZE, 66, 0xFF11151E);
        g.fill(54, 54, 76, 76, 0xFF11151E);
        g.fill(55, 55, 75, 75, 0xFF9A5CC6);
        found.forEach((name, at) -> {
            int x = (int) spot(at[0]), y = (int) spot(at[1]);
            g.fill(x - 2, y - 2, x + 2, y + 2, Ui.GOLD);
            g.pose().pushMatrix();
            g.pose().translate(Math.min(x + 3, SIZE - f.width(name) * 0.6f), y - 2);
            g.pose().scale(0.6f, 0.6f);
            g.text(f, name, 0, 0, Ui.GOLD, true);
            g.pose().popMatrix();
        });
        var me = Minecraft.getInstance().player;
        if (me != null && here()) MapIcon.arrow(g, spot(me.getX()), spot(me.getZ()), me.getYRot() + 180, Ui.WHITE, 1);
        else MapIcon.arrow(g, 90, 40, 45, Ui.WHITE, 1);
    }

    @Override public String trackerTitle() { return "Crystal Hollows"; }
    @Override public String headerText() {
        var me = Minecraft.getInstance().player;
        if (me == null || !here()) return "";
        // everything deep down is the Magma Fields
        return me.getY() < 64 ? "Magma" : "Y " + (int) me.getY();
    }
    @Override public int accent() { return Ui.PURPLE; }
    @Override public Config.HudPos hudPos() { return Config.INSTANCE.crystalHud; }
    @Override public boolean showing() { return here(); }
    @Override public boolean recent() { return false; }
    @Override public boolean paused() { return false; }
    @Override public void togglePause() {}
    @Override public void resetTracker() { found.clear(); }
    @Override public List<Row> rows() { return List.of(Row.canvas(SIZE, SIZE, this::paint)); }
}
