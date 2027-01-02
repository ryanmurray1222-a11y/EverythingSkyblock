package dev.everythingsb.features.ah;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.util.List;

/** Click an accessory in the bag to find it on the AH, and a better search screen for the AH and bazaar. */
public class SearchModule implements Module {
    /** While you search, or look at what a search found: other panels would only be in the way. */
    public static boolean searching(net.minecraft.client.gui.screens.Screen screen) {
        if (screen instanceof SearchScreen || screen instanceof net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen) return true;
        if (screen == null) return false;
        // results are titled like: Bazaar > "drill"
        String title = Stacks.clean(screen.getTitle().getString());
        return title.contains("\"") || title.toLowerCase().contains("search");
    }

    private boolean inBag;

    @Override public String id() { return "search"; }
    @Override public String name() { return "AH and Bazaar Search"; }

    private ItemStack hovered = ItemStack.EMPTY;
    private long hoveredAt;

    @Override
    public void init() {
        // works in every menu, and doesn't depend on clicks
        ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> { hovered = stack; hoveredAt = System.currentTimeMillis(); });
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            SearchSign.opened(screen);
            if (screen instanceof AbstractContainerScreen<?>) ScreenKeyboardEvents.afterKeyPress(screen).register((s, event) -> {
                if (!Keys.FIND_ON_AH.matches(event) || System.currentTimeMillis() - hoveredAt > 500) return;
                String accessory = Market.accessory(hovered), id = Stacks.id(hovered);
                String name = accessory != null ? accessory : id.isEmpty() ? Stacks.name(hovered) : Market.name(id);
                if (!name.isBlank()) Commands.leave("ahs " + name);
            });
        });
        ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
            if (!inBag || Minecraft.getInstance().gui.screen() == null || Config.INSTANCE.disabled.contains(id())) return;
            if (Config.INSTANCE.bagClick >= 0 && Market.accessory(stack) != null)
                lines.add(Component.literal("§b" + (Config.INSTANCE.bagClick == 0 ? "Left" : "Middle") + " click: find on AH §8(Shift: normal click)"));
        });
    }

    @Override
    public void tick(Minecraft mc) {
        inBag = mc.gui.screen() != null && mc.gui.screen().getTitle().getString().contains("Accessory Bag");
    }

    @Override
    public boolean slotClick(Containers.View v, ItemStack stack, int button) {
        Config c = Config.INSTANCE;
        if (Minecraft.getInstance().hasShiftDown()) return false;
        if (v.title().contains("Accessory Bag") && button == c.bagClick) {
            String name = Market.accessory(stack);
            if (name == null) return false;
            Commands.leave("ahs " + name);
            return true;
        }
        return false;
    }

    @Override
    public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {
        node.executes(c -> { Screens.open(() -> new SearchScreen(false)); return 1; })
            .then(net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal("bazaar").executes(c -> { Screens.open(() -> new SearchScreen(true)); return 1; }));
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Search", ui -> {
            Config c = Config.INSTANCE;
            ui.header("Search");
            ui.button("Open auction search", ">", () -> Screens.open(() -> new SearchScreen(false)));
            ui.button("Open bazaar search", ">", () -> Screens.open(() -> new SearchScreen(true)));
            ui.toggle("Use it instead of the search sign", c.searchScreen, () -> c.searchScreen = !c.searchScreen);
            ui.button("Clear auction history", String.valueOf(c.searchHistory.size()), c.searchHistory::clear);
            ui.button("Clear bazaar history", String.valueOf(c.bazaarHistory.size()), c.bazaarHistory::clear);
            ui.header("Accessory bag");
            ui.button("Find on AH", c.bagClick == 0 ? "LEFT CLICK" : c.bagClick == 2 ? "MIDDLE CLICK" : "OFF",
                    () -> c.bagClick = c.bagClick == 0 ? 2 : c.bagClick == 2 ? -1 : 0);
            ui.note("Hold Shift or right click to use the bag normally. Finding an accessory on the AH uses /ahs, which needs a Booster Cookie.");
        }));
    }
}
