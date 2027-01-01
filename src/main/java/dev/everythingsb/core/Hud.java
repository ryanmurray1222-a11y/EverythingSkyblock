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
        var p = t.hudPos();
        var spec = new Panel.Spec(t.trackerTitle().toUpperCase(), t.paused() ? "PAUSED" : t.headerText(), t.accent(), t.rows());
        return draw(g, font, spec, p.x, p.y, p.scale, mouseX, mouseY, hits, inventory ? t : null);
    }

    /** Draws a panel at a screen position and adds its clickable areas in screen coordinates. */
    public static Box draw(GuiGraphicsExtractor g, Font font, Panel.Spec spec, int x, int y, float scale,
                           int mouseX, int mouseY, List<Hit> hits, Tracker controls) {
        List<Hit> local = new ArrayList<>();
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        boolean clickable = controls != null || hits != null;
        Box box = Panel.draw(g, font, spec, clickable ? (mouseX - x) / scale : -1, (mouseY - y) / scale, local, controls);
        g.pose().popMatrix();
        if (hits != null) for (Hit h : local)
            hits.add(new Hit(x + h.x() * scale, y + h.y() * scale, h.w() * scale, h.h() * scale, h.action()));
        return box;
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
