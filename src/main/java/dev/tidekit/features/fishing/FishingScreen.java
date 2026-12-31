package dev.tidekit.features.fishing;

import dev.tidekit.util.*;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Drag to move the tracker, scroll to resize it. */
public class FishingScreen extends Screen {
    private final FishingTracker mod;

    FishingScreen(FishingTracker mod) {
        super(Component.literal("Fishing Tracker Settings"));
        this.mod = mod;
    }

    @Override
    protected void init() {
        Config c = Config.INSTANCE;
        button(0, "Prices: " + c.priceMode, () ->
                c.priceMode = Config.PriceMode.values()[(c.priceMode.ordinal() + 1) % 3]);
        button(1, "Tracker: " + onOff(c.visible), () -> c.visible = !c.visible);
        button(2, "Stats: " + onOff(c.showStats), () -> c.showStats = !c.showStats);
        button(3, "Next upgrade: " + onOff(c.showUpgrade), () -> c.showUpgrade = !c.showUpgrade);
        button(4, "Reset position and size", () -> { c.x = 6; c.y = 40; c.scale = 1; });
        button(5, "Reset kills since RNG", () -> c.killsSinceRng = 0);
        button(8, "Bait: " + c.bait.replace("_BAIT", ""), () -> {
            java.util.List<String> baits = java.util.List.of("NONE", "MINNOW_BAIT", "FISH_BAIT", "LIGHT_BAIT",
                    "DARK_BAIT", "SPIKED_BAIT", "SPOOKY_BAIT", "CARROT_BAIT", "BLESSED_BAIT", "WHALE_BAIT",
                    "ICE_BAIT", "SHARK_BAIT", "CORRUPTED_BAIT");
            c.bait = baits.get((baits.indexOf(c.bait) + 1) % baits.size());
        });
        link(9, "Past sessions", "Past sessions", FishingTracker::pastLines);
        link(6, "Best spots", "Best spots", History::ranking);
        link(7, "Gear upgrades", "Gear upgrades", () -> mod.gearLines(minecraft.player));
    }

    private static String onOff(boolean b) { return b ? "on" : "off"; }

    private void button(int row, String label, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> { action.run(); rebuildWidgets(); })
                .bounds(width - 170, 10 + row * 22, 160, 20).build());
    }

    private void link(int row, String label, String title, java.util.function.Supplier<java.util.List<String>> lines) {
        addRenderableWidget(Button.builder(Component.literal(label),
                        b -> minecraft.gui.setScreen(new InfoScreen(title, lines.get())))
                .bounds(width - 170, 10 + row * 22, 160, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        g.text(font, "Drag to move, scroll to resize", 6, height - 14, 0xFFFFFFFF, true);
        mod.draw(g);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (super.mouseDragged(event, dx, dy)) return true;
        Config c = Config.INSTANCE;
        c.x = Math.clamp((int) event.x(), 3, width - 20);
        c.y = Math.clamp((int) event.y(), 3, height - 20);
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sx, double sy) {
        Config c = Config.INSTANCE;
        c.scale = Math.clamp(c.scale + (float) sy * 0.1f, 0.5f, 2.5f);
        return true;
    }

    @Override
    public void removed() { Config.INSTANCE.save(); }

    @Override
    public boolean isPauseScreen() { return false; }
}
