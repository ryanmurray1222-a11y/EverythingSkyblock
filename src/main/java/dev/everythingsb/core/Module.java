package dev.everythingsb.core;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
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
    default void hud(GuiGraphicsExtractor g, Minecraft mc) {}
    /** Add to this module's /tk <id> command. */
    default void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {}
    /** Items this module wants live prices for. */
    default Collection<String> priceIds() { return List.of(); }
    default void shutdown() {}
    /** Tabs this module adds to the /se menu. */
    default List<Page> pages() { return List.of(); }
}
