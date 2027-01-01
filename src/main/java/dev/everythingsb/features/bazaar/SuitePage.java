package dev.everythingsb.features.bazaar;

import binscout.core.Coins;
import dev.everythingsb.core.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import skysuite.Page;
import skysuite.Tab;
import java.util.ArrayList;
import java.util.List;
import java.util.function.*;

/** Shows a Bazaar Helper or BinScout settings tab in this mod's style, without changing that code. */
public class SuitePage extends Screen implements Page {
    private static final int ROW = 18, TOP = 24;
    private static final class Entry {
        Supplier<String> label;
        String help = "";
        Runnable action;
        EditBox box;
        boolean heading;
    }

    private final Tab tab;
    private final List<Entry> entries = new ArrayList<>();
    private final List<Hud.Hit> hits = new ArrayList<>();
    private int scroll;

    public SuitePage(Tab tab) {
        super(Component.literal(tab.name()));
        this.tab = tab;
    }

    private int w() { return Math.min(360, width - 16); }
    private int h() { return Math.min(300, height - 16); }
    private int left() { return (width - w()) / 2; }
    private int top() { return (height - h()) / 2; }
    private int visible() { return Math.max(1, (h() - TOP - 6) / ROW); }

    @Override
    protected void init() {
        entries.clear();
        tab.build(this);
        place();
    }

    private void place() {
        scroll = Math.clamp(scroll, 0, Math.max(0, entries.size() - visible()));
        for (int i = 0; i < entries.size(); i++) {
            EditBox box = entries.get(i).box;
            if (box == null) continue;
            box.visible = i >= scroll && i < scroll + visible();
            box.setY(top() + TOP + (i - scroll) * ROW + 2);
            if (!box.visible && box.isFocused()) setFocused(null);
        }
    }

    private Entry add(Supplier<String> label, String help) {
        Entry e = new Entry();
        e.label = label;
        e.help = help;
        entries.add(e);
        return e;
    }

    @Override public void heading(String text) { add(() -> text.toUpperCase(), "").heading = true; }
    @Override public void toggle(String name, String help, BooleanSupplier value, Runnable flip) {
        add(() -> name + ": " + (value.getAsBoolean() ? "§aON" : "§7OFF"), help).action = flip;
    }
    @Override public void choice(Supplier<String> label, String help, Runnable action) { add(label, help).action = action; }
    @Override public void button(String name, String help, Runnable action) { add(() -> name + ": >", help).action = action; }
    @Override public void chatButton(String name, String help, Runnable action) {
        button(name, help, () -> { onClose(); action.run(); });
    }

    @Override
    public void number(String name, String help, String value, double min, double max, DoubleConsumer setter) {
        EditBox box = new EditBox(font, left() + w() - 78, 0, 68, 14, Component.literal(name));
        box.setMaxLength(16);
        box.setValue(value);
        box.setTooltip(Tooltip.create(Component.literal(help)));
        box.setResponder(text -> {
            try {
                double amount = Coins.parse(text);
                if (amount < min || amount > max) throw new NumberFormatException(text);
                setter.accept(amount);
                box.setTextColor(Ui.WHITE);
            } catch (NumberFormatException e) {
                box.setTextColor(Ui.RED);
            }
        });
        add(() -> name, help).box = box;
        addRenderableWidget(box);
    }

    @Override public void reload() { rebuildWidgets(); }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        int x = left(), y = top(), w = w();
        Panel.frame(g, x, y, w, h(), Ui.GOLD);
        g.text(font, "§l" + tab.name().toUpperCase(), x + 10, y + 7, Ui.WHITE, true);
        hits.clear();
        boolean overBack = mouseX >= x + w - 50 && mouseX < x + w - 8 && mouseY >= y + 4 && mouseY < y + 17;
        g.text(font, "< Back", x + w - 10 - font.width("< Back"), y + 7, overBack ? Ui.WHITE : Ui.GOLD, true);
        hits.add(new Hud.Hit(x + w - 50, y + 4, 42, 13, () -> Menu.open("Bazaar + AH")));
        String help = "";
        for (int i = scroll; i < Math.min(entries.size(), scroll + visible()); i++) {
            Entry e = entries.get(i);
            int ry = y + TOP + (i - scroll) * ROW;
            boolean over = mouseX >= x + 6 && mouseX < x + w - 6 && mouseY >= ry && mouseY < ry + ROW - 2;
            if (e.heading) {
                g.fill(x + 8, ry + 2, x + w - 8, ry + 3, 0xFF3A404C);
                g.text(font, e.label.get(), x + 10, ry + 6, Ui.GOLD, true);
                continue;
            }
            g.fill(x + 6, ry, x + w - 6, ry + ROW - 2, over && e.action != null ? 0xFF2A3446 : 0xFF181E29);
            String[] parts = e.label.get().split(": ", 2);
            g.text(font, parts[0], x + 12, ry + 4, Ui.WHITE, true);
            if (parts.length > 1) g.text(font, parts[1], x + w - 12 - font.width(parts[1]), ry + 4, Ui.ACCENT, true);
            if (e.action != null) hits.add(new Hud.Hit(x + 6, ry, w - 12, ROW - 2, e.action));
            if (over && e.box == null) help = e.help;
        }
        if (entries.size() > visible()) {
            int track = visible() * ROW, thumb = Math.max(12, track * visible() / entries.size());
            int ty = y + TOP + (track - thumb) * scroll / (entries.size() - visible());
            g.fill(x + w - 4, ty, x + w - 2, ty + thumb, Ui.DIM);
        }
        super.extractRenderState(g, mouseX, mouseY, delta);
        if (!help.isEmpty()) g.setComponentTooltipForNextFrame(font, List.of(Component.literal(help)), mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return Hud.click(List.copyOf(hits), event.x(), event.y()) || super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sx, double sy) {
        scroll -= (int) Math.signum(sy) * 2;
        place();
        return true;
    }

    @Override public void removed() { super.removed(); tab.save(); }
    @Override public boolean isPauseScreen() { return false; }
}
