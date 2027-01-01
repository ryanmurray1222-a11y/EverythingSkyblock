package dev.everythingsb.core;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** The arrow that marks someone on a map. */
public final class MapIcon {
    private static final String[] SHAPE = {"...#...", "..#o#..", "..#o#..", ".#ooo#.", ".#ooo#.", "#oo#oo#", "##...##"};

    /** degrees: 0 points up, clockwise. */
    public static void arrow(GuiGraphicsExtractor g, float x, float y, float degrees, int color, float scale) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().rotate((float) Math.toRadians(degrees));
        g.pose().scale(scale, scale);
        g.pose().translate(-3.5f, -3.5f);
        for (int row = 0; row < SHAPE.length; row++) for (int i = 0; i < 7; i++) {
            char c = SHAPE[row].charAt(i);
            if (c != '.') g.fill(i, row, i + 1, row + 1, c == '#' ? 0xFF000000 : color);
        }
        g.pose().popMatrix();
    }
}
