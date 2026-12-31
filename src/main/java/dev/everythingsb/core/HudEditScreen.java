package dev.everythingsb.core;

import dev.everythingsb.util.Config;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Left-drag moves the fishing tracker, right-drag the foraging one. Scroll resizes the last one dragged. */
public class HudEditScreen extends Screen {
    private Config.HudPos selected = Config.INSTANCE.fishingHud;

    public HudEditScreen() { super(Component.literal("Move trackers")); }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        g.text(font, "Left-drag: fishing. Right-drag: foraging. Scroll: resize. Esc: done.", 10, height - 16, 0xFFFFFFFF, true);
        box(g, Config.INSTANCE.fishingHud, "Fishing Tracker");
        box(g, Config.INSTANCE.foragingHud, "Foraging Tracker");
    }

    private void box(GuiGraphicsExtractor g, Config.HudPos p, String name) {
        g.pose().pushMatrix();
        g.pose().translate(p.x, p.y);
        g.pose().scale(p.scale, p.scale);
        g.fill(-3, -3, 120, 60, 0x90000000);
        g.text(font, name, 0, 0, Ui.ACCENT, true);
        g.pose().popMatrix();
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        selected = event.button() == 1 ? Config.INSTANCE.foragingHud : Config.INSTANCE.fishingHud;
        selected.x = Math.clamp((int) event.x(), 3, width - 20);
        selected.y = Math.clamp((int) event.y(), 3, height - 20);
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sx, double sy) {
        selected.scale = Math.clamp(selected.scale + (float) sy * 0.1f, 0.5f, 2.5f);
        return true;
    }

    @Override
    public void removed() { Config.INSTANCE.save(); }

    @Override
    public boolean isPauseScreen() { return false; }
}
