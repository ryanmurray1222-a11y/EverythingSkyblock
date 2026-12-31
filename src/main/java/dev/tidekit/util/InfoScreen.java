package dev.tidekit.util;


import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.List;

/** A plain list of text. Esc closes it. */
public class InfoScreen extends Screen {
    private final java.util.function.Supplier<List<String>> source;
    private int scroll;

    public InfoScreen(String title, List<String> lines) {
        this(title, () -> lines);
    }

    public InfoScreen(String title, java.util.function.Supplier<List<String>> source) {
        super(Component.literal(title));
        this.source = source;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sx, double sy) {
        scroll = Math.max(0, Math.min(source.get().size() - 1, scroll - (int) Math.signum(sy)));
        return true;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        g.text(font, getTitle().getString(), 20, 20, 0xFF55FFFF, true);
        List<String> lines = source.get();
        for (int i = scroll; i < lines.size(); i++) g.text(font, lines.get(i), 20, 40 + (i - scroll) * 12, 0xFFFFFFFF, true);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
