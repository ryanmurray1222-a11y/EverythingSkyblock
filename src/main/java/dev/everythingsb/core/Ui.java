package dev.everythingsb.core;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import java.util.ArrayList;
import java.util.List;

/** Draws rows and cards top to bottom and remembers what can be clicked. */
public final class Ui {
    public static final int ACCENT = 0xFF4FDDB3, GOLD = 0xFFFFC44D, GREEN = 0xFF55E07F, PURPLE = 0xFFE389F2,
            BLUE = 0xFF78C6FF, RED = 0xFFFC8181, WHITE = 0xFFFFFFFF, LABEL = 0xFFAAB2C3, DIM = 0xFF70798B;
    private static final int CARD = 0xFF181E29, OVER = 0xFF2A3446, TRACK = 0xFF262D3B;
    record Hit(int x, int y, int w, int h, Runnable action) {}

    final List<Hit> hits = new ArrayList<>(), sliders = new ArrayList<>();
    private final GuiGraphicsExtractor g;
    private final Font font;
    private final int x, w, mouseX, mouseY;
    int y;
    /** While searching: only what contains this is drawn. */
    String find;
    /** The page being searched, named above its first match. */
    String page;

    private boolean skip(String label) {
        if (find == null) return false;
        if (!label.toLowerCase().contains(find)) return true;
        if (page != null) {
            g.text(font, page.toUpperCase(), x, y + 3, ACCENT, true);
            y += 14;
            page = null;
        }
        return false;
    }

    Ui(GuiGraphicsExtractor g, Font font, int x, int y, int w, int mouseX, int mouseY) {
        this.g = g; this.font = font; this.x = x; this.y = y; this.w = w; this.mouseX = mouseX; this.mouseY = mouseY;
    }

    public void header(String text) {
        if (find != null) return;
        g.fill(x, y + 2, x + w, y + 3, 0xFF3A404C);
        g.text(font, text.toUpperCase(), x, y + 8, ACCENT, true);
        y += 21;
    }

    public void note(String text) {
        if (find != null) return;
        for (String line : wrap(text, w)) {
            g.text(font, line, x, y, LABEL, true);
            y += 10;
        }
        y += 4;
    }

    public void button(String label, String value, Runnable action) { button(label, value, null, action); }

    private void button(String label, String value, Boolean on, Runnable action) {
        if (skip(label)) return;
        boolean over = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 20;
        g.fill(x, y, x + w, y + 20, over ? OVER : Panel.fade(CARD, Panel.menuOpacity()));
        g.text(font, label, x + 8, y + 6, WHITE, true);
        g.text(font, value, x + w - 8 - font.width(value), y + 6, on == null ? ACCENT : on ? GREEN : DIM, true);
        hits.add(new Hit(x, y, w, 20, action));
        y += 23;
    }

    public void toggle(String label, boolean on, Runnable action) {
        if (skip(label)) return;
        button(label, on ? "ON" : "OFF", on, action);
        g.fill(x, y - 23, x + 2, y - 3, on ? GREEN : DIM);
    }

    /** A 0 to 100 percent bar. Click or drag it. */
    public void slider(String label, int value, java.util.function.IntConsumer set) {
        if (skip(label)) return;
        int from = x + 8, length = w - 16;
        button(label, value + "%", () -> {});
        hits.removeLast();
        g.fill(from, y - 7, from + length, y - 5, TRACK);
        g.fill(from, y - 7, from + length * value / 100, y - 5, ACCENT);
        g.fill(from + length * value / 100 - 1, y - 9, from + length * value / 100 + 2, y - 3, WHITE);
        int next = Math.clamp(Math.round((mouseX - from) * 20f / length) * 5, 0, 100);
        Hit hit = new Hit(x, y - 23, w, 20, () -> set.accept(next));
        hits.add(hit);
        sliders.add(hit);
    }

    /** True while the settings search looks through every page. */
    public boolean searching() { return find != null; }

    /** A value with - and + buttons. Holding Shift steps ten times as far. */
    public void stepper(String label, String value, java.util.function.IntConsumer step) {
        if (skip(label)) return;
        int size = net.minecraft.client.Minecraft.getInstance().hasShiftDown() ? 10 : 1, right = x + w - 8;
        g.fill(x, y, x + w, y + 20, Panel.fade(CARD, Panel.menuOpacity()));
        g.text(font, label, x + 8, y + 6, WHITE, true);
        small("-", right - 92, () -> step.accept(-size));
        small("+", right - 14, () -> step.accept(size));
        g.text(font, value, right - 46 - font.width(value) / 2, y + 6, ACCENT, true);
        y += 23;
    }

    private void small(String text, int left, Runnable action) {
        Panel.button(g, font, text, left, y + 3, 14, 14, ACCENT, mouseX >= left && mouseX < left + 14 && mouseY >= y + 3 && mouseY < y + 17);
        hits.add(new Hit(left, y + 3, 14, 14, action));
    }

    /** One of a row of small buttons. */
    public record Chip(String label, boolean on, Runnable action) {}

    /** Small buttons next to each other, over as many rows as they need. */
    public void chips(List<Chip> chips) {
        if (find != null) return;
        int left = x;
        for (Chip c : chips) {
            int width = font.width(c.label()) + 12;
            if (left > x && left + width > x + w) { left = x; y += 18; }
            Panel.button(g, font, c.label(), left, y, width, 15, c.on() ? ACCENT : LABEL, mouseX >= left && mouseX < left + width && mouseY >= y && mouseY < y + 15);
            hits.add(new Hit(left, y, width, 15, c.action()));
            left += width + 4;
        }
        y += 20;
    }

    /** Plain label and value. */
    public void line(String label, String value, int color) {
        if (skip(label)) return;
        g.text(font, label, x, y, LABEL, true);
        g.text(font, value, x + w - 4 - font.width(value), y, color, true);
        y += 12;
    }

    /** Like line, but clickable. */
    public void link(String label, String value, int color, Runnable action) {
        if (skip(label)) return;
        if (mouseX >= x && mouseX < x + w && mouseY >= y - 2 && mouseY < y + 10) g.fill(x, y - 2, x + w, y + 10, OVER);
        hits.add(new Hit(x, y - 2, w, 12, action));
        line(label, value, color);
    }

    /** A small clickable checklist line. */
    public void check(String label, boolean done, Runnable action) {
        if (skip(label)) return;
        boolean over = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 13;
        if (over) g.fill(x, y, x + w, y + 13, OVER);
        g.fill(x + 3, y + 2, x + 11, y + 10, done ? GREEN : TRACK);
        g.text(font, label, x + 16, y + 2, done ? GREEN : WHITE, true);
        hits.add(new Hit(x, y, w, 13, action));
        y += 14;
    }

    /** A card with a coloured edge. bar is 0..1, or negative for none. */
    public void card(String title, String right, String body, int accent, float bar) { card(title, right, body, accent, bar, null); }

    /** With an action, the whole card can be clicked. */
    public void card(String title, String right, String body, int accent, float bar, Runnable action) {
        if (skip(title)) return;
        List<String> lines = wrap(body, w - 16);
        int height = 20 + lines.size() * 10 + (bar >= 0 ? 6 : 0);
        boolean over = action != null && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + height;
        g.fill(x, y, x + w, y + height, over ? OVER : Panel.fade(CARD, Panel.menuOpacity()));
        if (action != null) hits.add(new Hit(x, y, w, height, action));
        g.fill(x, y, x + 3, y + height, accent);
        g.text(font, title, x + 9, y + 6, WHITE, true);
        g.text(font, right, x + w - 8 - font.width(right), y + 6, accent, true);
        for (int i = 0; i < lines.size(); i++) g.text(font, lines.get(i), x + 9, y + 18 + i * 10, LABEL, true);
        if (bar >= 0) {
            g.fill(x + 9, y + height - 6, x + w - 8, y + height - 4, TRACK);
            g.fill(x + 9, y + height - 6, x + 9 + (int) ((w - 17) * Math.min(1, bar)), y + height - 4, accent);
        }
        y += height + 5;
    }

    private List<String> wrap(String text, int width) { return Panel.wrap(font, text, width); }
}
