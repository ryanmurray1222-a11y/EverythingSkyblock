package dev.everythingsb.core;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import java.util.ArrayList;
import java.util.List;

/** The one look every menu and tracker shares: dark card, coloured top edge, tinted title bar, columns and thin bars. */
public final class Panel {
    /** What a module shows beside a container menu. */
    public record Spec(String title, String right, int accent, List<Tracker.Row> rows, int minWidth) {
        public Spec(String title, String right, int accent, List<Tracker.Row> rows) { this(title, right, accent, rows, 0); }
        /** Never narrower than this, so clicking something doesn't resize the panel. */
        public Spec atLeast(int width) { return new Spec(title, right, accent, rows, Math.max(width, minWidth)); }
    }

    private static final int PAD = 6, TITLE = 17, MIN = 130, TIP_WIDTH = 190;

    /** Background, top edge and title bar. */
    public static void frame(GuiGraphicsExtractor g, int x, int y, int w, int h, int accent) { frame(g, x, y, w, h, accent, menuOpacity()); }

    /** Whole-screen menus keep a little background, or they couldn't be read. */
    public static float menuOpacity() { return Math.max(0.3f, dev.everythingsb.util.Config.INSTANCE.trackerOpacity / 100f); }

    static int fade(int color, float opacity) { return color & 0xFFFFFF | (int) ((color >>> 24) * opacity) << 24; }

    /** opacity is 0 for no background to 1 for the normal one. */
    public static void frame(GuiGraphicsExtractor g, int x, int y, int w, int h, int accent, float opacity) {
        int edge = fade(0xFF0A0D14, opacity);
        g.fill(x - 1, y - 1, x + w + 1, y, edge);
        g.fill(x - 1, y + h, x + w + 1, y + h + 1, edge);
        g.fill(x - 1, y, x, y + h, edge);
        g.fill(x + w, y, x + w + 1, y + h, edge);
        int bands = 12;
        for (int i = 0; i < bands; i++)
            g.fill(x, y + h * i / bands, x + w, y + h * (i + 1) / bands, fade(blend(0xF81A1F2B, 0xF80E121A, i / (float) (bands - 1)), opacity));
        for (int i = 0; i < 8; i++) g.fill(x, y + 2 + i * 2, x + w, y + 4 + i * 2, fade(accent & 0xFFFFFF | (64 - i * 8) << 24, opacity));
        g.fill(x, y, x + w, y + 2, fade(accent, opacity));
    }

    /** A flat button in the same style. */
    public static void button(GuiGraphicsExtractor g, Font font, String label, int x, int y, int w, int h, int color, boolean over) {
        g.fill(x, y, x + w, y + h, over ? 0xFF2D3A4F : 0xFF1C2330);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, color, true);
    }

    private static int blend(int a, int b, float t) {
        int out = 0;
        for (int s = 0; s < 32; s += 8) {
            int from = a >>> s & 255, to = b >>> s & 255;
            out |= (int) (from + (to - from) * t) << s;
        }
        return out;
    }

    private static int mids(Font f, List<Tracker.Row> rows) {
        return rows.stream().filter(r -> r.mid() != null).mapToInt(r -> f.width(r.mid())).max().orElse(0);
    }

    private static int rights(Font f, List<Tracker.Row> rows) {
        return rows.stream().filter(r -> r.mid() != null && r.right() != null).mapToInt(r -> f.width(r.right())).max().orElse(0);
    }

    private static int height(Font f, Tracker.Row r, int inner) {
        return switch (r.kind()) {
            case LINE -> 7;
            case CANVAS -> r.color() + 3;
            case SECTION -> 13;
            case TIP -> wrap(f, r.text(), inner - 8).size() * 10;
            case TEXT -> r.bar() >= 0 ? 14 : 11;
        };
    }

    public static int width(Font f, Spec s, boolean buttons) {
        int mid = mids(f, s.rows()), right = rights(f, s.rows());
        int w = Math.max(MIN, f.width("§l" + s.title()) + f.width(s.right()) + 14);
        for (var r : s.rows()) {
            int label = f.width(r.text());
            if (r.kind() == Tracker.Row.Kind.CANVAS) w = Math.max(w, r.valueColor());
            else if (r.kind() == Tracker.Row.Kind.TIP) w = Math.max(w, Math.min(TIP_WIDTH, label + 8));
            else if (r.mid() != null) w = Math.max(w, label + 10 + mid + (right > 0 ? 10 + right : 0));
            else w = Math.max(w, label + (r.right() == null ? 0 : 10 + f.width(r.right())));
        }
        return Math.max(s.minWidth(), w + PAD * 2);
    }

    public static int height(Font f, Spec s, int width, boolean buttons) {
        int h = TITLE + 4 + (buttons ? 29 : 0);
        for (var r : s.rows()) h += height(f, r, width - PAD * 2);
        return h + 3;
    }

    /** Draws at 0,0 of the current pose. mx and my are in the same space. Clicks are added in that space too. */
    public static Hud.Box draw(GuiGraphicsExtractor g, Font f, Spec s, double mx, double my, List<Hud.Hit> hits, Tracker controls, float opacity) {
        int w = width(f, s, controls != null), h = height(f, s, w, controls != null), left = PAD, edge = w - PAD;
        frame(g, 0, 0, w, h, s.accent(), opacity);
        g.text(f, "§l" + s.title(), left, 6, Ui.WHITE, true);
        g.text(f, s.right(), edge - f.width(s.right()), 6, s.accent(), true);
        int y = TITLE + 4;
        if (controls != null) {
            int half = (edge - left - 4) / 2;
            button(g, f, controls.paused() ? "Resume" : "Pause", left, y, half, 12, Ui.GOLD, in(mx, my, left, y, half, 12));
            button(g, f, "Reset", edge - half, y, half, 12, Ui.RED, in(mx, my, edge - half, y, half, 12));
            hits.add(new Hud.Hit(left, y, half, 12, controls::togglePause));
            hits.add(new Hud.Hit(edge - half, y, half, 12, controls::resetTracker));
            y += 14;
            var config = dev.everythingsb.util.Config.INSTANCE;
            button(g, f, "Prices: " + config.priceMode.label, left, y, edge - left, 12, Ui.ACCENT, in(mx, my, left, y, edge - left, 12));
            hits.add(new Hud.Hit(left, y, edge - left, 12, config::nextPriceMode));
            y += 15;
        }
        int right = rights(f, s.rows());
        for (var r : s.rows()) {
            int rowHeight = height(f, r, w - PAD * 2);
            if (r.remove() != null) {
                if (in(mx, my, 2, y - 1, w - 4, rowHeight)) g.fill(2, y - 1, w - 2, y - 1 + rowHeight, 0x40FFFFFF);
                hits.add(new Hud.Hit(2, y - 1, w - 4, rowHeight, r.remove()));
            }
            switch (r.kind()) {
                case LINE -> g.fill(left, y + 2, edge, y + 3, 0xFF3A404C);
                case CANVAS -> {
                    g.pose().pushMatrix();
                    g.pose().translate(left + (edge - left - r.valueColor()) / 2f, y);
                    r.paint().draw(g, f);
                    g.pose().popMatrix();
                }
                case TIP -> {
                    g.fill(left, y + 3, left + 2, y + 5, Ui.GOLD);
                    int ty = y;
                    for (String line : wrap(f, r.text(), w - PAD * 2 - 8)) { g.text(f, line, left + 8, ty, r.color(), true); ty += 10; }
                }
                default -> {
                    boolean section = r.kind() == Tracker.Row.Kind.SECTION;
                    int ty = section ? y + 2 : y;
                    g.text(f, r.text(), left, ty, section ? s.accent() : r.color(), true);
                    if (r.right() != null) g.text(f, r.right(), edge - f.width(r.right()), ty, r.valueColor(), true);
                    if (r.mid() != null)
                        g.text(f, r.mid(), edge - (right > 0 ? right + 10 : 0) - f.width(r.mid()), ty, r.valueColor(), true);
                    if (r.bar() >= 0) {
                        g.fill(left, y + 10, edge, y + 12, 0xFF262D3B);
                        g.fill(left, y + 10, left + (int) ((edge - left) * r.bar()), y + 12, r.valueColor());
                    }
                }
            }
            y += rowHeight;
        }
        return new Hud.Box(w, h);
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    public static List<String> wrap(Font font, String text, int width) {
        List<String> out = new ArrayList<>();
        String line = "";
        for (String word : text.split(" ")) {
            String next = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && font.width(next) > width) { out.add(line); line = word; }
            else line = next;
        }
        if (!line.isEmpty()) out.add(line);
        return out;
    }
}
