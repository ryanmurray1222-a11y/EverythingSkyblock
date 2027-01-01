package dev.everythingsb.core;

import bazaarhelper.BazaarHelper;
import dev.everythingsb.util.Stacks;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Lets modules add panels, clicks and overlays to chest menus. */
public final class Containers {
    public static final int MENU_WIDTH = 176;

    /** An open chest menu. slots leaves out your own inventory. */
    public record View(Screen screen, String title, List<Slot> slots, int left, int top) {
        Slot at(double x, double y) {
            for (Slot s : slots)
                if (x >= left + s.x && x < left + s.x + 16 && y >= top + s.y && y < top + s.y + 16) return s;
            return null;
        }

        /** Slot number in the menu, or -1. */
        public int indexOf(ItemStack stack) {
            for (int i = 0; i < slots.size(); i++) if (slots.get(i).getItem() == stack) return i;
            return -1;
        }
    }

    private static View view(Screen screen, int width, int height) {
        if (!(screen instanceof AbstractContainerScreen<?> c) || screen instanceof InventoryScreen || !BazaarHelper.isOnSkyBlock()) return null;
        int count = c.getMenu().slots.size() - 36;
        // only chest menus: full rows of nine above your inventory
        if (count < 9 || count > 54 || count % 9 != 0) return null;
        List<Slot> slots = new ArrayList<>();
        for (int i = 0; i < count; i++) slots.add(c.getMenu().slots.get(i));
        return new View(screen, Stacks.clean(screen.getTitle().getString()), slots,
                (width - MENU_WIDTH) / 2, (height - 114 - count / 9 * 18) / 2);
    }

    public static void register(Supplier<List<Module>> modules) {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?>) || screen instanceof InventoryScreen) return;
            List<Hud.Hit> hits = new ArrayList<>();
            ScreenEvents.afterTick(screen).register(s -> {
                View v = view(s, w, h);
                if (v == null) return;
                lastTitle = v.title();
                lastOpen = System.currentTimeMillis();
                modules.get().forEach(m -> m.menuTick(v));
            });
            // item descriptions are drawn after the foreground, so they cover this
            boolean[] under = new boolean[1];
            ScreenEvents.afterForeground(screen).register((s, g, mouseX, mouseY, delta) -> {
                View v = view(s, w, h);
                if (v != null) for (Module m : modules.get()) m.menuUnder(g, v, mouseX, mouseY);
                under[0] = true;
            });
            ScreenMouseEvents.allowMouseScroll(screen).register((s, x, y, sideways, amount) -> !scroll(x, y, amount));
            ScreenEvents.afterExtract(screen).register((s, g, mouseX, mouseY, delta) -> {
                hits.clear();
                View v = view(s, w, h);
                if (v != null && !under[0]) for (Module m : modules.get()) m.menuUnder(g, v, mouseX, mouseY);
                under[0] = false;
                PANELS.clear();
                if (v != null) draw(g, v, modules.get(), hits, w, h, mouseX, mouseY);
            });
            if (OPEN.screen == null || !OPEN.screen.getTitle().getString().equals(screen.getTitle().getString())) SIZES.clear();
            OPEN.hits = hits;
            OPEN.screen = screen;
            OPEN.width = w;
            OPEN.height = h;
            OPEN.modules = modules;
            ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> !click(s, event, "event"));
        });
    }

    private record Area(int x, int y, int w, int h, Module module) {}
    private static final java.util.Map<String, int[]> SIZES = new java.util.HashMap<>();
    private static final List<Area> PANELS = new ArrayList<>();
    /** The chest menu seen last and when, for signs that open from it. */
    public static String lastTitle = "";
    public static long lastOpen;

    private static boolean scroll(double x, double y, double amount) {
        if (amount == 0) return false;
        for (Area a : List.copyOf(PANELS))
            if (x >= a.x() && x < a.x() + a.w() && y >= a.y() && y < a.y() + a.h() && a.module().panelScroll(amount > 0 ? -1 : 1)) return true;
        return false;
    }

    /** The menu that was opened last, for clicks. */
    private static final class Open {
        Screen screen;
        List<Hud.Hit> hits = List.of();
        int width, height;
        Supplier<List<Module>> modules;
    }
    private static final Open OPEN = new Open();
    private static long clickedAt;
    /** The last few clicks and commands, for /se debug. */
    public static final java.util.ArrayDeque<String> LOG = new java.util.ArrayDeque<>();
    public static void note(String what) {
        LOG.addLast(String.format("%tT %s", System.currentTimeMillis(), what));
        while (LOG.size() > 12) LOG.removeFirst();
    }
    /** What the last click did. */
    public static String lastClick = "none seen";

    /** Returns true if the click was used by this mod and the game shouldn't see it. */
    public static boolean click(Screen screen, MouseButtonEvent event, String from) {
        if (screen != OPEN.screen) return false;
        String used = handle(screen, event);
        // both paths see a normal click; only one seeing it means something blocked the other
        boolean both = from.equals("backup") && System.currentTimeMillis() - clickedAt < 50;
        clickedAt = System.currentTimeMillis();
        lastClick = (both ? "event+backup" : from) + " button " + event.button() + " at " + (int) event.x() + "," + (int) event.y() + " -> " + used;
        note(lastClick);
        return used.startsWith("used");
    }

    private static String handle(Screen screen, MouseButtonEvent event) {
        if (Hud.click(List.copyOf(OPEN.hits), event.x(), event.y())) return "used by a panel";
        View v = view(screen, OPEN.width, OPEN.height);
        if (v == null) return "not a SkyBlock chest menu (" + screen.getClass().getSimpleName() + ", on SkyBlock: " + BazaarHelper.isOnSkyBlock() + ")";
        for (Module m : OPEN.modules.get()) if (m.menuClick(v, event.x(), event.y(), event.button())) return "used by " + m.id();
        Slot slot = v.at(event.x(), event.y());
        if (slot == null || slot.getItem().isEmpty()) return "no item there";
        String name = Stacks.name(slot.getItem());
        for (Module m : OPEN.modules.get()) if (m.slotClick(v, slot.getItem(), event.button())) return "used by " + m.id() + " on " + name;
        return "left to the game on " + name;
    }

    private static void draw(GuiGraphicsExtractor g, View v, List<Module> modules, List<Hud.Hit> hits, int w, int h, int mouseX, int mouseY) {
        var font = Minecraft.getInstance().font;
        int x = v.left() + MENU_WIDTH + 4, y = 4;
        for (Module m : modules) for (Panel.Spec shown : m.panels(v)) {
            Panel.Spec spec = shown;
            // the biggest this panel has been in this menu, so it doesn't change size when something in it is clicked
            int[] size = SIZES.computeIfAbsent(v.title() + "/" + spec.title(), k -> new int[2]);
            size[0] = Math.max(size[0], Panel.width(font, spec, false));
            spec = spec.atLeast(size[0]);
            int pw = size[0], ph = size[1] = Math.max(size[1], Panel.height(font, spec, pw, false));
            // shrink to whatever room is left beside the menu
            float scale = Math.max(0.4f, Math.min(1, Math.min((w - x - 4) / (float) pw, (h - y - 4) / (float) ph)));
            Hud.draw(g, font, spec, x, y, scale, mouseX, mouseY, hits, null);
            PANELS.add(new Area(x, y, (int) (pw * scale), (int) (ph * scale), m));
            y += (int) (ph * scale) + 5;
        }
        Slot over = v.at(mouseX, mouseY);
        ItemStack hovered = over == null ? ItemStack.EMPTY : over.getItem();
        for (Module m : modules) m.menuOverlay(g, v, hovered, mouseX, mouseY);
    }
}
