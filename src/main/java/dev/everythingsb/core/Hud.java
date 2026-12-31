package dev.everythingsb.core;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import java.util.ArrayList;
import java.util.List;

/** Draws trackers. In the inventory they get pause and reset buttons and clickable items. */
public final class Hud {
    public record Hit(double x, double y, double w, double h, Runnable action) {}
    public record Box(int width, int height) {}

    public static Box draw(GuiGraphicsExtractor g, Font font, Tracker t, boolean inventory,
                           int mouseX, int mouseY, List<Hit> hits) {
        List<Tracker.Row> rows = new ArrayList<>(t.rows());
        int top = inventory ? 1 : 0;
        int width = rows.stream().mapToInt(r -> font.width(r.text())).max().orElse(60);
        if (inventory) width = Math.max(width, 110);
        int height = (rows.size() + top) * 10;
        var p = t.hudPos();
        double mx = (mouseX - p.x) / p.scale, my = (mouseY - p.y) / p.scale;

        g.pose().pushMatrix();
        g.pose().translate(p.x, p.y);
        g.pose().scale(p.scale, p.scale);
        g.fill(-3, -3, width + 3, height + 1, 0xA0000000);
        if (inventory) {
            String pause = t.paused() ? "[Resume]" : "[Pause]";
            int resetX = font.width(pause) + 8;
            g.text(font, pause, 0, 0, Ui.GOLD, true);
            g.text(font, "[Reset]", resetX, 0, 0xFFFC8181, true);
            hits.add(hit(p, 0, 0, font.width(pause), t::togglePause));
            hits.add(hit(p, resetX, 0, font.width("[Reset]"), t::resetTracker));
        }
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            int y = (i + top) * 10;
            if (inventory && row.remove() != null) {
                if (mx >= 0 && mx < width && my >= y && my < y + 10) g.fill(-3, y - 1, width + 3, y + 9, 0x60FC8181);
                hits.add(hit(p, 0, y, width, row.remove()));
            }
            g.text(font, row.text(), 0, y, 0xFFFFFFFF, true);
        }
        g.pose().popMatrix();
        return new Box(width, height);
    }

    private static Hit hit(dev.everythingsb.util.Config.HudPos p, int x, int y, int w, Runnable action) {
        return new Hit(p.x + x * p.scale, p.y + y * p.scale, w * p.scale, 10 * p.scale, action);
    }

    public static boolean click(List<Hit> hits, double x, double y) {
        for (Hit h : hits) {
            if (x >= h.x() && x < h.x() + h.w() && y >= h.y() && y < h.y() + h.h()) {
                h.action().run();
                return true;
            }
        }
        return false;
    }
}
