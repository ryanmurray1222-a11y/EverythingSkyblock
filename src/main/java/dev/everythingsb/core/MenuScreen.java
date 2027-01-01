package dev.everythingsb.core;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import java.util.ArrayList;
import java.util.List;

/** The single settings window: tabs on the left, the chosen page on the right. */
public class MenuScreen extends Screen {
    /** Tabs that sit inside another one. */
    private static final java.util.Map<String, List<String>> INSIDE = java.util.Map.of(
            "General", List.of("Bazaar + AH", "Search", "Buttons"), "Mining", List.of("Corpses", "Mineshaft"), "Dungeons", List.of("Essence"));
    private static final int TAB_ROW = 20;

    private static String parent(String page) {
        for (var e : INSIDE.entrySet()) if (e.getValue().contains(page)) return e.getKey();
        return page;
    }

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

    private EditBox box;
    private String search = "";

    @Override
    protected void init() {
        int left = (width - panelW()) / 2, top = (height - panelH()) / 2;
        box = new EditBox(font, left + 146, top + 4, Math.clamp(panelW() - 270, 40, 130), 13, Component.literal("Search settings"));
        box.setMaxLength(30);
        box.setValue(search);
        box.setResponder(t -> { search = t.trim().toLowerCase(); scroll = 0; });
        addRenderableWidget(box);
    }

    /** Settings from every page whose name contains what you typed, and pages with a matching name. */
    private void results(Ui ui) {
        for (Page p : pages) if (p.title().toLowerCase().contains(search)) ui.button("Open " + p.title(), ">", () -> open(p.title()));
        ui.find = search;
        for (Page p : pages) { ui.page = p.title(); p.content().accept(ui); }
        ui.find = null;
        if (ui.hits.isEmpty()) ui.note("Nothing found for \"" + search + "\".");
    }

    private void open(String page) { current = page; scroll = 0; search = ""; box.setValue(""); }

    private int panelW() { return Math.min(440, width - 16); }
    private int panelH() { return Math.min(300, height - 16); }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        int pw = panelW(), ph = panelH(), left = (width - pw) / 2, top = (height - ph) / 2;
        Panel.frame(g, left, top, pw, ph, Ui.ACCENT);
        g.text(font, "§lEVERYTHING SKYBLOCK", left + 10, top + 7, Ui.WHITE, true);
        g.text(font, current.toUpperCase(), left + pw - 10 - font.width(current.toUpperCase()), top + 7, Ui.ACCENT, true);
        box.extractRenderState(g, mouseX, mouseY, delta);
        if (search.isEmpty() && !box.isFocused()) g.text(font, "Search...", box.getX() + 4, box.getY() + 3, Ui.DIM, true);
        hits.clear();

        int tabTop = top + 24, tabBottom = top + ph - 6;
        tabScroll = (int) Math.clamp((long) tabScroll, 0, Math.max(0, pages.stream().filter(p -> parent(p.title()).equals(p.title())).count() * 18 - (tabBottom - tabTop)));
        int tabY = tabTop - tabScroll;
        Page shown = pages.getFirst();
        g.enableScissor(left, tabTop, left + 102, tabBottom);
        for (Page p : pages) {
            if (p.title().equals(current)) shown = p;
            if (!parent(p.title()).equals(p.title())) continue;
            boolean on = p.title().equals(parent(current)), over = mouseX >= left + 8 && mouseX < left + 98 && mouseY >= tabY && mouseY < tabY + 16;
            g.fill(left + 8, tabY, left + 98, tabY + 16, on || over ? 0xFF2A3446 : Panel.fade(0xFF181E29, Panel.menuOpacity()));
            if (on) g.fill(left + 8, tabY, left + 10, tabY + 16, Ui.ACCENT);
            g.text(font, p.title(), left + 16, tabY + 4, on ? Ui.WHITE : Ui.LABEL, true);
            if (tabY + 16 > tabTop && tabY < tabBottom)
                hits.add(new Ui.Hit(left + 8, tabY, 90, 16, () -> open(p.title())));
            tabY += 18;
        }
        g.disableScissor();

        int cx = left + 108, cy = top + 22, cw = pw - 118, bottom = top + ph - 8;
        List<String> inside = search.isEmpty() ? INSIDE.get(parent(current)) : null;
        if (inside != null) {
            int x = cx;
            List<String> row = new ArrayList<>(List.of(parent(current)));
            row.addAll(inside);
            for (String name : row) {
                int w = font.width(name) + 12;
                Panel.button(g, font, name, x, cy, w, 15, name.equals(current) ? Ui.ACCENT : Ui.LABEL, mouseX >= x && mouseX < x + w && mouseY >= cy && mouseY < cy + 15);
                hits.add(new Ui.Hit(x, cy, w, 15, () -> { current = name; scroll = 0; }));
                x += w + 4;
            }
            cy += TAB_ROW;
        }
        int clipTop = cy;
        Ui ui = new Ui(g, font, cx, cy - scroll, cw, mouseX, mouseY);
        g.enableScissor(cx, cy, cx + cw, bottom);
        if (search.isEmpty()) shown.content().accept(ui);
        else results(ui);
        g.disableScissor();
        sliders.clear();
        sliders.addAll(ui.sliders);
        contentHeight = ui.y + scroll - cy;
        for (Ui.Hit h : ui.hits) if (h.y() + h.h() > clipTop && h.y() < bottom) hits.add(h);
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
        int max = Math.max(0, contentHeight - (panelH() - 30 - (search.isEmpty() && INSIDE.containsKey(parent(current)) ? TAB_ROW : 0)));
        scroll = Math.clamp(scroll - (int) (sy * 20), 0, max);
        return true;
    }

    @Override
    public void removed() { dev.everythingsb.util.Config.INSTANCE.save(); }

    @Override
    public boolean isPauseScreen() { return false; }
}
