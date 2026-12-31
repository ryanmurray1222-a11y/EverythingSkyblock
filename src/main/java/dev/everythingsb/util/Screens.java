package dev.everythingsb.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import java.util.function.Supplier;

/** Opens a screen on the next tick, so closing chat after a command doesn't close it again. */
public final class Screens {
    private static Supplier<Screen> pending;

    public static void open(Supplier<Screen> screen) { pending = screen; }

    public static void tick(Minecraft mc) {
        if (pending == null) return;
        Screen screen = pending.get();
        pending = null;
        mc.gui.setScreen(screen);
    }
}
