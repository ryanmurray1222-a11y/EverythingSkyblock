package dev.tidekit.core;

import dev.tidekit.util.Config;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.List;

/** Turn modules on and off. */
public class MainScreen extends Screen {
    private final List<Module> modules;

    public MainScreen(List<Module> modules) {
        super(Component.literal("Tidekit"));
        this.modules = modules;
    }

    @Override
    protected void init() {
        int y = 40;
        for (Module m : modules) {
            boolean on = !Config.INSTANCE.disabled.contains(m.id());
            addRenderableWidget(Button.builder(Component.literal(m.name() + ": " + (on ? "on" : "off")), b -> {
                if (!Config.INSTANCE.disabled.remove(m.id())) Config.INSTANCE.disabled.add(m.id());
                Config.INSTANCE.save();
                rebuildWidgets();
            }).bounds(width / 2 - 100, y, 200, 20).build());
            y += 24;
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
