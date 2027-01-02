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
            "General", List.of("Bazaar + AH", "Search", "Buttons"), "Mining", List.of("Corpses", "Mineshaft", "Heart Trees"), "Dungeons", List.of("Essence"), "Hunting", List.of("Critters", "Shard Prices"));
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
        tabScroll = (int) Math.clamp((long) tabScroll, 0, tabMax(tabBottom - tabTop));
        bar(g, left + 101, tabTop, tabBottom, tabScroll, tabMax(tabBottom - tabTop), false, mouseX, mouseY);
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

        int cx = left + 108, cy = top + 22, cw = pw - 122, bottom = top + ph - 8;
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
        int max = Math.max(0, contentHeight - (bottom - clipTop));
        // a page can get shorter while it's open
        if (scroll > max) scroll = max;
        bar(g, left + pw - 9, clipTop, bottom, scroll, max, true, mouseX, mouseY);
    }

    private int tabMax(int room) { return (int) Math.max(0, pages.stream().filter(p -> parent(p.title()).equals(p.title())).count() * 18 - room); }

    /** A scroll bar: where it is, how far it goes and whether it belongs to the page or the tabs. */
    private record Bar(int x, int top, int height, int thumb, int max, boolean page) {}
    private Bar pageBar, tabBar, dragged;
    /** Where on the thumb it was grabbed. */
    private double grabbed;

    private void bar(GuiGraphicsExtractor g, int x, int top, int bottom, int at, int max, boolean page, int mouseX, int mouseY) {
        int height = bottom - top, thumb = max <= 0 ? height : Math.max(16, height * height / (height + max));
        Bar b = max <= 0 ? null : new Bar(x, top, height, thumb, max, page);
        if (page) pageBar = b; else tabBar = b;
        if (b == null) return;
        int y = top + (height - thumb) * at / max;
        boolean on = dragged != null && dragged.page() == page || over(b, mouseX, mouseY);
        g.fill(x, top, x + 4, bottom, 0xFF181E29);
        g.fill(x, y, x + 4, y + thumb, on ? Ui.ACCENT : Ui.DIM);
    }

    private static boolean over(Bar b, double x, double y) { return b != null && x >= b.x() - 2 && x < b.x() + 6 && y >= b.top() && y < b.top() + b.height(); }

    private void drag(double y) {
        int to = (int) Math.round((y - grabbed - dragged.top()) * dragged.max() / Math.max(1, dragged.height() - dragged.thumb()));
        to = Math.clamp(to, 0, dragged.max());
        if (dragged.page()) scroll = to; else tabScroll = to;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragged = null;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        dragged = over(pageBar, event.x(), event.y()) ? pageBar : over(tabBar, event.x(), event.y()) ? tabBar : null;
        if (dragged != null) {
            int thumbTop = dragged.top() + (dragged.height() - dragged.thumb()) * (dragged.page() ? scroll : tabScroll) / dragged.max();
            // a click beside the thumb brings its middle there
            grabbed = event.y() >= thumbTop && event.y() < thumbTop + dragged.thumb() ? event.y() - thumbTop : dragged.thumb() / 2.0;
            drag(event.y());
            return true;
        }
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
        if (dragged != null) { drag(event.y()); return true; }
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
