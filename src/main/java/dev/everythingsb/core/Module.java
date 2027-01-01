package dev.everythingsb.core;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.util.Collection;
import java.util.List;

/** Every tracker, solver and helper implements this. Override only what you need. */
public interface Module {
    String id();
    String name();
    /** False if the module menu can't switch it off. */
    default boolean canDisable() { return true; }
    default void init() {}
    default void tick(Minecraft mc) {}
    default void chat(Component message, boolean overlay) {}
    /** True to keep this message out of chat. chat() has already seen it. */
    default boolean hides(Component message) { return false; }
    default void hud(GuiGraphicsExtractor g, Minecraft mc) {}
    /** Add to this module's /tk <id> command. */
    default void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {}
    /** Items this module wants live prices for. */
    default Collection<String> priceIds() { return List.of(); }
    default void shutdown() {}
    /** Panels to show beside an open chest menu. */
    default List<Panel.Spec> panels(Containers.View view) { return List.of(); }
    /** Runs every tick while a chest menu is open. */
    default void menuTick(Containers.View view) {}
    /** Return true to swallow a click on a menu slot. button: 0 left, 1 right, 2 middle. */
    default boolean slotClick(Containers.View view, ItemStack stack, int button) { return false; }
    /** A click anywhere on a chest menu, before slots. Return true to swallow it. */
    default boolean menuClick(Containers.View view, double x, double y, int button) { return false; }
    /** Draw over an open chest menu. hovered is empty when the mouse isn't on a menu slot. */
    default void menuOverlay(GuiGraphicsExtractor g, Containers.View view, ItemStack hovered, int mouseX, int mouseY) {}
    /** Like menuOverlay, but item descriptions are drawn on top of it. */
    default void menuUnder(GuiGraphicsExtractor g, Containers.View view, int mouseX, int mouseY) {}
    /** Scrolling over one of this module's panels. steps is negative for up. Return true if it was used. */
    default boolean panelScroll(int steps) { return false; }
    /** Tabs this module adds to the /se menu. */
    default List<Page> pages() { return List.of(); }
}
