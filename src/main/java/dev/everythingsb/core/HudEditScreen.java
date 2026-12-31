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

    public HudEditScreen(List<Tracker> trackers) {
        super(Component.literal("Edit trackers"));
        this.trackers = trackers;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        g.text(font, "Drag to move. Scroll to resize. Esc to save.", 10, height - 16, 0xFFFFFFFF, true);
        for (Tracker t : trackers) boxes.put(t, Hud.draw(g, font, t, false, mouseX, mouseY, new ArrayList<>()));
    }

    @Override
    protected void init() {
        addRenderableWidget(net.minecraft.client.gui.components.Button.builder(Component.literal("Reset positions"), b -> {
            int x = 6;
            for (Tracker t : trackers) {
                var p = t.hudPos();
                p.x = x;
                p.y = 40;
                p.scale = 1;
                x += 160;
            }
        }).bounds(width / 2 - 60, height - 44, 120, 20).build());
    }

    private Tracker at(double x, double y) {
        for (Tracker t : trackers.reversed()) {
            var p = t.hudPos();
            var box = boxes.get(t);
            if (box != null && x >= p.x - 3 && y >= p.y - 3
                    && x <= p.x + box.width() * p.scale + 3 && y <= p.y + box.height() * p.scale + 3) return t;
        }
        return null;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        selected = at(event.x(), event.y());
        if (selected == null) return super.mouseClicked(event, doubleClick);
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
