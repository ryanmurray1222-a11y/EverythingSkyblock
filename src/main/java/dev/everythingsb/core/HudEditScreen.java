package dev.everythingsb.core;

import dev.everythingsb.util.Config;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import java.util.*;

/** Drag a tracker to move it, scroll over it to resize it. */
public class HudEditScreen extends Screen {
    private final List<Tracker> trackers;
    private final Map<Tracker, Hud.Box> boxes = new HashMap<>();
    private Tracker selected;
    private double grabX, grabY;
    private boolean separated;

    public HudEditScreen(List<Tracker> trackers) {
        super(Component.literal("Edit trackers"));
        this.trackers = new ArrayList<>(trackers.stream().filter(Tracker::editable).toList());
    }

    /** Two in the same place hide each other, so put them side by side. */
    private void separate() {
        separated = true;
        for (int i = 0; i < trackers.size(); i++) for (int j = 0; j < i; j++) {
            var a = trackers.get(j).hudPos();
            var b = trackers.get(i).hudPos();
            if (Math.abs(a.x - b.x) < 8 && Math.abs(a.y - b.y) < 8) b.x = Math.max(1, b.x > width / 2 ? b.x - 152 : b.x + 152);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        for (Tracker t : trackers) Hud.settle(g, font, t);
        if (!separated) separate();
        for (Tracker t : trackers) boxes.put(t, Hud.draw(g, font, t, false, mouseX, mouseY, null));
        if (selected != null && boxes.get(selected) != null) {
            var p = selected.hudPos();
            int w = (int) (boxes.get(selected).width() * p.scale), h = (int) (boxes.get(selected).height() * p.scale);
            g.fill(p.x - 2, p.y - 2, p.x + w + 2, p.y - 1, Ui.GOLD);
            g.fill(p.x - 2, p.y + h + 1, p.x + w + 2, p.y + h + 2, Ui.GOLD);
            g.fill(p.x - 2, p.y - 1, p.x - 1, p.y + h + 1, Ui.GOLD);
            g.fill(p.x + w + 1, p.y - 1, p.x + w + 2, p.y + h + 1, Ui.GOLD);
        }
        int x = width / 2 - 110, y = height - 46;
        Panel.frame(g, x, y, 220, 40, Ui.ACCENT);
        g.text(font, "Drag to move. Scroll to resize. Esc saves.", x + 8, y + 7, Ui.LABEL, true);
        Panel.button(g, font, "Reset positions", x + 60, y + 21, 100, 14, Ui.GOLD, overReset(mouseX, mouseY));
    }

    private boolean overReset(double mx, double my) {
        int x = width / 2 - 50, y = height - 25;
        return mx >= x && mx < x + 100 && my >= y && my < y + 14;
    }

    private void resetPositions() {
        int x = 6;
        for (Tracker t : trackers) {
            var p = t.hudPos();
            p.x = x;
            p.y = 40;
            p.scale = 1;
            x += 150;
        }
        separated = false;
    }

    private Tracker at(double x, double y) {
        for (Tracker t : trackers.reversed()) {
            var p = t.hudPos();
            var box = boxes.get(t);
            if (box != null && x >= p.x && y >= p.y
                    && x <= p.x + box.width() * p.scale && y <= p.y + box.height() * p.scale) return t;
        }
        return null;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (overReset(event.x(), event.y())) { resetPositions(); return true; }
        selected = at(event.x(), event.y());
        if (selected == null) return super.mouseClicked(event, doubleClick);
        // on top while you move it
        trackers.remove(selected);
        trackers.add(selected);
        grabX = event.x() - selected.hudPos().x;
        grabY = event.y() - selected.hudPos().y;
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (selected == null) return super.mouseDragged(event, dx, dy);
        var p = selected.hudPos();
        p.x = Math.clamp((int) (event.x() - grabX), 0, width - 20);
        p.y = Math.clamp((int) (event.y() - grabY), 0, height - 20);
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sx, double sy) {
        Tracker t = at(x, y);
        if (t != null) t.hudPos().scale = Math.clamp(t.hudPos().scale + (float) sy * 0.1f, 0.5f, 2.5f);
        return true;
    }

    @Override
    public void removed() { Config.INSTANCE.save(); }

    @Override
    public boolean isPauseScreen() { return false; }
}
