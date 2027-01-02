package dev.everythingsb.core;

import dev.everythingsb.util.Config;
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
        var spec = spec(t);
        int[] at = onScreen(g, font, t, spec, inventory);
        float scale = fit(g, font, spec, p.scale, inventory);
        Box box = draw(g, font, spec, at[0], at[1], scale, mouseX, mouseY, hits, inventory ? t : null, Config.INSTANCE.trackerOpacity / 100f);
        // in units of the chosen size, which is what positions are worked out with
        return new Box((int) (box.width() * scale / p.scale), (int) (box.height() * scale / p.scale));
    }

    /** Smaller than chosen if it wouldn't fit on the screen. */
    private static float fit(GuiGraphicsExtractor g, Font font, Panel.Spec spec, float scale, boolean buttons) {
        int h = Panel.height(font, spec, Panel.width(font, spec, buttons), buttons);
        return Math.min(scale, (g.guiHeight() - 4f) / h);
    }

    private static Panel.Spec spec(Tracker t) {
        return new Panel.Spec(t.trackerTitle().toUpperCase(), t.paused() ? "PAUSED" : t.headerText(), t.accent(), t.rows());
    }

    /** Where a tracker goes, moved back if it would hang off a smaller screen. */
    private static int[] onScreen(GuiGraphicsExtractor g, Font font, Tracker t, Panel.Spec spec, boolean buttons) {
        var p = t.hudPos();
        int w = Panel.width(font, spec, buttons), h = Panel.height(font, spec, w, buttons);
        float scale = fit(g, font, spec, p.scale, buttons);
        return new int[] {Math.max(1, Math.min(p.x, g.guiWidth() - (int) (w * scale) - 1)),
                Math.max(1, Math.min(p.y, g.guiHeight() - (int) (h * scale) - 1))};
    }

    /** Saves the moved-back position, so dragging starts from where the tracker is drawn. */
    static void settle(GuiGraphicsExtractor g, Font font, Tracker t) {
        int[] at = onScreen(g, font, t, spec(t), false);
        t.hudPos().x = at[0];
        t.hudPos().y = at[1];
    }

    /** Draws a panel at a screen position and adds its clickable areas in screen coordinates. */
    public static Box draw(GuiGraphicsExtractor g, Font font, Panel.Spec spec, int x, int y, float scale,
                           int mouseX, int mouseY, List<Hit> hits, Tracker controls) {
        return draw(g, font, spec, x, y, scale, mouseX, mouseY, hits, controls, Config.INSTANCE.trackerOpacity / 100f);
    }

    private static Box draw(GuiGraphicsExtractor g, Font font, Panel.Spec spec, int x, int y, float scale,
                            int mouseX, int mouseY, List<Hit> hits, Tracker controls, float opacity) {
        List<Hit> local = new ArrayList<>();
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        boolean clickable = controls != null || hits != null;
        Box box = Panel.draw(g, font, spec, clickable ? (mouseX - x) / scale : -1, (mouseY - y) / scale, local, controls, opacity);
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
