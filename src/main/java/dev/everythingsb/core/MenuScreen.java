package dev.everythingsb.core;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import java.util.ArrayList;
import java.util.List;

/** The single settings window: tabs on the left, the chosen page on the right. */
public class MenuScreen extends Screen {
    private final List<Page> pages;
    private String current;
    private int scroll, contentHeight;
    private final List<Ui.Hit> hits = new ArrayList<>();

    public MenuScreen(List<Page> pages, String start) {
        super(Component.literal("Everything Skyblock"));
        this.pages = pages;
        this.current = start;
    }

    public String page() { return current; }

    private int panelW() { return Math.min(440, width - 16); }
    private int panelH() { return Math.min(300, height - 16); }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        int pw = panelW(), ph = panelH(), left = (width - pw) / 2, top = (height - ph) / 2;
        g.fill(left, top, left + pw, top + ph, 0xF0111827);
        g.fill(left, top, left + pw, top + 2, Ui.ACCENT);
        g.text(font, "Everything Skyblock", left + 10, top + 10, 0xFFFFFFFF, true);
        hits.clear();

        int tabY = top + 30;
        Page shown = pages.getFirst();
        for (Page p : pages) {
            boolean on = p.title().equals(current);
            if (on) shown = p;
            g.fill(left + 8, tabY, left + 98, tabY + 16, on ? 0xFF2D3A4F : 0xFF1F2937);
            if (on) g.fill(left + 8, tabY, left + 10, tabY + 16, Ui.ACCENT);
            g.text(font, p.title(), left + 16, tabY + 4, on ? 0xFFFFFFFF : 0xFFA0AEC0, false);
            hits.add(new Ui.Hit(left + 8, tabY, 90, 16, () -> { current = p.title(); scroll = 0; }));
            tabY += 18;
        }

        int cx = left + 108, cy = top + 28, cw = pw - 118, bottom = top + ph - 8;
        Ui ui = new Ui(g, font, cx, cy - scroll, cw, mouseX, mouseY);
        g.enableScissor(cx, cy, cx + cw, bottom);
        shown.content().accept(ui);
        g.disableScissor();
        contentHeight = ui.y + scroll - cy;
        for (Ui.Hit h : ui.hits) if (h.y() + h.h() > cy && h.y() < bottom) hits.add(h);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        for (Ui.Hit h : hits) {
            if (event.x() >= h.x() && event.x() < h.x() + h.w() && event.y() >= h.y() && event.y() < h.y() + h.h()) {
                h.action().run();
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sx, double sy) {
        int max = Math.max(0, contentHeight - (panelH() - 36));
        scroll = Math.clamp(scroll - (int) (sy * 20), 0, max);
        return true;
    }

    @Override
    public void removed() { dev.everythingsb.util.Config.INSTANCE.save(); }

    @Override
    public boolean isPauseScreen() { return false; }
}
