package dev.everythingsb.features.inventory;

import bazaarhelper.BazaarHelper;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import java.util.List;
import java.util.Set;

/** Alt click a slot in your inventory to lock it. What's in a locked slot can't be dropped, moved or sold. */
public class SlotLock implements Module {
    private static long warnedAt;

    @Override public String id() { return "slotlock"; }
    @Override public String name() { return "Slot Locking"; }

    private static boolean on() { return !Config.INSTANCE.disabled.contains("slotlock") && BazaarHelper.isOnSkyBlock(); }

    /** Which slot of your own inventory this is, or -1. */
    private static int index(Slot slot) {
        var player = Minecraft.getInstance().player;
        return slot == null || player == null || slot.container != player.getInventory() ? -1 : slot.getContainerSlot();
    }

    /** Called before every slot click. Returns true if the game should ignore it. */
    public static boolean blocks(Slot slot, int button, String input) {
        if (!on()) return false;
        Set<Integer> locked = Config.INSTANCE.lockedSlots;
        int at = index(slot);
        if (at >= 0 && Minecraft.getInstance().hasAltDown()) {
            if (!locked.remove(at)) locked.add(at);
            Config.INSTANCE.save();
            return true;
        }
        // number keys swap with a hotbar slot, and double clicks pull the same item out of every slot
        boolean stop = locked.contains(at) || input.equals("SWAP") && locked.contains(button) || input.equals("PICKUP_ALL") && !locked.isEmpty();
        if (stop && !input.equals("PICKUP_ALL")) warn();
        return stop;
    }

    public static boolean blocksDrop() {
        var player = Minecraft.getInstance().player;
        // in dungeons the drop key uses your class ability and never drops anything
        boolean stop = on() && !Place.dungeon && player != null && Config.INSTANCE.lockedSlots.contains(player.getInventory().getSelectedSlot());
        if (stop) warn();
        return stop;
    }

    private static void warn() {
        if (System.currentTimeMillis() - warnedAt < 3000) return;
        warnedAt = System.currentTimeMillis();
        Commands.say("That slot is locked. Alt click it in your inventory to unlock it.");
    }

    @Override
    public void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (screen instanceof AbstractContainerScreen<?> menu)
                ScreenEvents.afterForeground(screen).register((s, g, mouseX, mouseY, delta) -> { if (on()) draw(g, s, menu.getMenu().slots); });
        });
    }

    private static void draw(GuiGraphicsExtractor g, Screen s, List<Slot> slots) {
        if (Config.INSTANCE.lockedSlots.isEmpty()) return;
        int left = ScreenSpot.left(s, 176), top = ScreenSpot.top(s, 166);
        g.nextStratum();
        for (Slot slot : slots) {
            if (!Config.INSTANCE.lockedSlots.contains(index(slot))) continue;
            int x = left + slot.x, y = top + slot.y;
            g.fill(x, y, x + 16, y + 1, Ui.RED);
            g.fill(x, y + 15, x + 16, y + 16, Ui.RED);
            g.fill(x, y, x + 1, y + 16, Ui.RED);
            g.fill(x + 15, y, x + 16, y + 16, Ui.RED);
            // a small padlock
            g.fill(x + 1, y + 3, x + 6, y + 7, Ui.RED);
            g.fill(x + 2, y + 1, x + 5, y + 2, Ui.RED);
            g.fill(x + 2, y + 2, x + 3, y + 3, Ui.RED);
            g.fill(x + 4, y + 2, x + 5, y + 3, Ui.RED);
        }
    }
}
