package dev.everythingsb.core;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import java.util.ArrayList;
import java.util.List;

/** Draws rows and cards top to bottom and remembers what can be clicked. */
public final class Ui {
    public static final int ACCENT = 0xFF4FD1C5, GOLD = 0xFFFFC857, GREEN = 0xFF7BD88F, PURPLE = 0xFFB794F4;
    record Hit(int x, int y, int w, int h, Runnable action) {}

    final List<Hit> hits = new ArrayList<>();
    private final GuiGraphicsExtractor g;
    private final Font font;
    private final int x, w, mouseX, mouseY;
    int y;

    Ui(GuiGraphicsExtractor g, Font font, int x, int y, int w, int mouseX, int mouseY) {
        this.g = g; this.font = font; this.x = x; this.y = y; this.w = w; this.mouseX = mouseX; this.mouseY = mouseY;
    }

    public void header(String text) {
        g.text(font, text, x, y + 4, ACCENT, true);
        g.fill(x, y + 15, x + w, y + 16, 0x55FFFFFF);
        y += 21;
    }

    public void note(String text) {
        for (String line : wrap(text, w)) {
            g.text(font, line, x, y, 0xFFA0AEC0, false);
            y += 10;
        }
        y += 4;
    }

    public void button(String label, String value, Runnable action) {
        boolean over = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 20;
        g.fill(x, y, x + w, y + 20, over ? 0xFF2D3A4F : 0xFF1F2937);
        g.text(font, label, x + 8, y + 6, 0xFFFFFFFF, false);
        g.text(font, value, x + w - 8 - font.width(value), y + 6, ACCENT, false);
        hits.add(new Hit(x, y, w, 20, action));
        y += 23;
    }

    public void toggle(String label, boolean on, Runnable action) {
        button(label, on ? "ON" : "OFF", action);
        g.fill(x, y - 23, x + 2, y - 3, on ? GREEN : 0xFF718096);
    }

    /** A small clickable checklist line. */
    public void check(String label, boolean done, Runnable action) {
        boolean over = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + 13;
        if (over) g.fill(x, y, x + w, y + 13, 0xFF2D3A4F);
        g.fill(x + 3, y + 2, x + 11, y + 10, done ? GREEN : 0xFF374151);
        g.text(font, label, x + 16, y + 2, done ? 0xFF718096 : 0xFFFFFFFF, false);
        hits.add(new Hit(x, y, w, 13, action));
        y += 14;
    }

    /** A card with a coloured edge. bar is 0..1, or negative for none. */
    public void card(String title, String right, String body, int accent, float bar) {
        List<String> lines = wrap(body, w - 16);
        int height = 20 + lines.size() * 10 + (bar >= 0 ? 6 : 0);
        g.fill(x, y, x + w, y + height, 0xFF1F2937);
        g.fill(x, y, x + 3, y + height, accent);
        g.text(font, title, x + 9, y + 6, 0xFFFFFFFF, true);
        g.text(font, right, x + w - 8 - font.width(right), y + 6, accent, true);
        for (int i = 0; i < lines.size(); i++) g.text(font, lines.get(i), x + 9, y + 18 + i * 10, 0xFFA0AEC0, false);
        if (bar >= 0) {
            g.fill(x + 9, y + height - 6, x + w - 8, y + height - 3, 0xFF374151);
            g.fill(x + 9, y + height - 6, x + 9 + (int) ((w - 17) * Math.min(1, bar)), y + height - 3, accent);
        }
        y += height + 5;
    }

    private List<String> wrap(String text, int width) {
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
