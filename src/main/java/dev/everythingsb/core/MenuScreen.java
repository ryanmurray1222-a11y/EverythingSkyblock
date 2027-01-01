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
    private int scroll, tabScroll, contentHeight;
    private final List<Ui.Hit> hits = new ArrayList<>(), sliders = new ArrayList<>();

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
        Panel.frame(g, left, top, pw, ph, Ui.ACCENT);
        g.text(font, "§lEVERYTHING SKYBLOCK", left + 10, top + 7, Ui.WHITE, true);
        g.text(font, current.toUpperCase(), left + pw - 10 - font.width(current.toUpperCase()), top + 7, Ui.ACCENT, true);
        hits.clear();

        int tabTop = top + 24, tabBottom = top + ph - 6;
        tabScroll = Math.clamp(tabScroll, 0, Math.max(0, pages.size() * 18 - (tabBottom - tabTop)));
        int tabY = tabTop - tabScroll;
        Page shown = pages.getFirst();
        g.enableScissor(left, tabTop, left + 102, tabBottom);
        for (Page p : pages) {
            boolean on = p.title().equals(current), over = mouseX >= left + 8 && mouseX < left + 98 && mouseY >= tabY && mouseY < tabY + 16;
            if (on) shown = p;
            g.fill(left + 8, tabY, left + 98, tabY + 16, on || over ? 0xFF2A3446 : 0xFF181E29);
            if (on) g.fill(left + 8, tabY, left + 10, tabY + 16, Ui.ACCENT);
            g.text(font, p.title(), left + 16, tabY + 4, on ? Ui.WHITE : Ui.LABEL, true);
            if (tabY + 16 > tabTop && tabY < tabBottom)
                hits.add(new Ui.Hit(left + 8, tabY, 90, 16, () -> { current = p.title(); scroll = 0; }));
            tabY += 18;
        }
        g.disableScissor();

        int cx = left + 108, cy = top + 22, cw = pw - 118, bottom = top + ph - 8;
        Ui ui = new Ui(g, font, cx, cy - scroll, cw, mouseX, mouseY);
        g.enableScissor(cx, cy, cx + cw, bottom);
        shown.content().accept(ui);
        g.disableScissor();
        sliders.clear();
        sliders.addAll(ui.sliders);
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
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        for (Ui.Hit h : List.copyOf(sliders)) {
            if (event.y() < h.y() || event.y() >= h.y() + h.h() || event.x() < h.x() || event.x() >= h.x() + h.w()) continue;
            h.action().run();
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sx, double sy) {
        if (x < (width - panelW()) / 2 + 104) {
            tabScroll -= (int) (sy * 18); // clamped when drawn
            return true;
        }
        int max = Math.max(0, contentHeight - (panelH() - 30));
        scroll = Math.clamp(scroll - (int) (sy * 20), 0, max);
        return true;
    }

    @Override
    public void removed() { dev.everythingsb.util.Config.INSTANCE.save(); }

    @Override
    public boolean isPauseScreen() { return false; }
}
