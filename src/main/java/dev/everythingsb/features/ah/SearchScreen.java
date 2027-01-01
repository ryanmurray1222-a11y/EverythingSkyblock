package dev.everythingsb.features.ah;

import dev.everythingsb.core.*;
import dev.everythingsb.util.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import java.util.ArrayList;
import java.util.List;

/** Search the auction house (with max pet level and stars) or the bazaar. Each has its own suggestions and history. */
public class SearchScreen extends Screen {
    private static final int W = 300, H = 222, MAX = 9;
    private static final String MASTER = "➊➋➌➍➎";
    private final List<Hud.Hit> hits = new ArrayList<>();
    private List<String> matches = List.of();
    private EditBox box;
    private String text = "";

    /** Fills in the sign this screen replaced, or null if it was opened another way. */
    private java.util.function.Consumer<String> sign;
    private final boolean bazaar;

    public SearchScreen(boolean bazaar) {
        super(Component.literal("Search"));
        this.bazaar = bazaar;
    }

    private List<String> history() { return bazaar ? Config.INSTANCE.bazaarHistory : Config.INSTANCE.searchHistory; }

    SearchScreen(boolean bazaar, java.util.function.Consumer<String> sign) {
        this(bazaar);
        this.sign = sign;
    }

    private void answer(String query) {
        var to = sign;
        sign = null;
        if (to != null) to.accept(query);
    }

    private int left() { return (width - W) / 2; }
    private int top() { return Math.max(4, (height - H) / 2); }

    @Override
    protected void init() {
        box = new EditBox(font, left() + 10, top() + 24, W - 20, 16, Component.literal("Search"));
        box.setMaxLength(60);
        box.setValue(text);
        box.setResponder(t -> { text = t; update(); });
        addRenderableWidget(box);
        setInitialFocus(box);
        update();
    }

    private void update() {
        String q = text.toLowerCase().trim();
        if (q.isEmpty()) { matches = List.of(); return; }
        List<String> starts = new ArrayList<>(), contains = new ArrayList<>();
        for (String name : bazaar ? Market.bazaarNames() : Market.names()) {
            String n = name.toLowerCase();
            if (n.startsWith(q)) starts.add(name);
            else if (n.contains(q)) contains.add(name);
        }
        starts.addAll(contains);
        matches = List.copyOf(starts.subList(0, Math.min(MAX, starts.size())));
    }

    /** Adds the pet level or stars the same way Hypixel writes them in item names. */
    private String query(String name) {
        Config c = Config.INSTANCE;
        if (bazaar) return name;
        if (Market.isPet(name)) {
            if (!c.searchMaxPet) return name;
            return "[Lvl " + (name.matches("(?i)(golden|jade|rose) dragon") ? 200 : 100) + "] " + name;
        }
        int s = c.searchStars;
        return name + (s == 0 ? "" : " " + "✪".repeat(Math.min(5, s)) + (s > 5 ? MASTER.charAt(s - 6) : ""));
    }

    private void search(String name) {
        if (name.isBlank()) return;
        Config c = Config.INSTANCE;
        String clean = name.trim();
        history().remove(clean);
        history().addFirst(clean);
        while (history().size() > 30) history().removeLast();
        c.save();
        boolean onSign = sign != null;
        answer(onSign ? query(clean) : "");
        onClose();
        if (!onSign) Commands.leave((bazaar ? "bz " : "ahs ") + query(clean));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        int x = left(), y = top();
        Config c = Config.INSTANCE;
        Panel.frame(g, x, y, W, H, bazaar ? Ui.GOLD : Ui.BLUE);
        g.text(font, bazaar ? "§lBAZAAR SEARCH" : "§lAUCTION SEARCH", x + 10, y + 6, Ui.WHITE, true);
        super.extractRenderState(g, mouseX, mouseY, delta);
        hits.clear();
        int sy = y + 45;
        if (!bazaar) {
            stars(g, x, sy, mouseX, mouseY);
            sy += 36;
        }

        boolean history = text.isBlank();
        List<String> list = history ? history() : matches;
        int ly = sy + 2;
        g.fill(x + 10, ly - 3, x + W - 10, ly - 2, 0xFF3A404C);
        g.text(font, history ? "HISTORY" : "MATCHES, OR PRESS ENTER FOR WHAT YOU TYPED", x + 10, ly + 1, Ui.ACCENT, true);
        ly += 13;
        if (list.isEmpty()) g.text(font, history ? "Your searches will show here." : "Press Enter to search for this.", x + 10, ly, Ui.LABEL, true);
        for (String name : List.copyOf(list).subList(0, Math.min(MAX, list.size()))) {
            if (ly + 12 > y + H) break;
            boolean over = mouseX >= x + 6 && mouseX < x + W - 6 && mouseY >= ly - 2 && mouseY < ly + 10;
            if (over) g.fill(x + 6, ly - 2, x + W - 6, ly + 10, 0xFF2A3446);
            g.text(font, name, x + 10, ly, Ui.WHITE, true);
            double price = Market.isPet(name) ? 0 : Market.buy(Market.idFor(name));
            String shown = price > 0 ? Fmt.num(price) : "";
            g.text(font, shown, x + W - 24 - font.width(shown), ly, Ui.GOLD, true);
            if (history) {
                g.text(font, "x", x + W - 17, ly, Ui.RED, true);
                hits.add(new Hud.Hit(x + W - 21, ly - 2, 14, 12, () -> history().remove(name)));
            }
            hits.add(new Hud.Hit(x + 6, ly - 2, W - 12, 12, () -> search(name)));
            ly += 12;
        }
    }

    /** Pet level and stars only mean something on the auction house. */
    private void stars(GuiGraphicsExtractor g, int x, int by, int mouseX, int mouseY) {
        Config c = Config.INSTANCE;
        int bw = (W - 24) / 2;
        button(g, "Max pet: " + (c.searchMaxPet ? "ON" : "OFF"), x + 10, by, bw, c.searchMaxPet ? Ui.GREEN : Ui.DIM,
                mouseX, mouseY, () -> c.searchMaxPet = !c.searchMaxPet);
        button(g, "No stars", x + 14 + bw, by, bw, c.searchStars == 0 ? Ui.GREEN : Ui.DIM, mouseX, mouseY, () -> c.searchStars = 0);
        int sx = x + 10, sy = by + 20;
        g.text(font, "Stars", sx, sy, Ui.LABEL, true);
        for (int i = 1; i <= 10; i++) {
            int star = i, px = sx + 34 + (i - 1) * 14;
            g.text(font, "✪", px, sy, i <= c.searchStars ? i > 5 ? Ui.RED : Ui.GOLD : Ui.DIM, true);
            hits.add(new Hud.Hit(px - 2, sy - 2, 13, 12, () -> c.searchStars = star));
        }
        if (c.searchStars > 0) g.text(font, String.valueOf(c.searchStars), sx + 180, sy, Ui.GOLD, true);
    }

    private void button(GuiGraphicsExtractor g, String label, int x, int y, int w, int color, int mx, int my, Runnable action) {
        Panel.button(g, font, label, x, y, w, 14, color, mx >= x && mx < x + w && my >= y && my < y + 14);
        hits.add(new Hud.Hit(x, y, w, 14, action));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return Hud.click(List.copyOf(hits), event.x(), event.y()) || super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isConfirmation()) { // Enter. The key numbers changed in 26.3
            search(text);
            return true;
        }
        return super.keyPressed(event);
    }

    /** The server waits for the sign, so closing without a search still answers it. */
    @Override
    public void removed() {
        answer("");
        Config.INSTANCE.save();
    }
    @Override public boolean isPauseScreen() { return false; }
}
