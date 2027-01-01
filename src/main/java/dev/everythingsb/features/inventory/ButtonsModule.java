package dev.everythingsb.features.inventory;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.*;

/** Seven buttons above and seven below your inventory, each opening a menu or warp you choose. */
public class ButtonsModule implements Module {
    private record Action(String command, String label, String icon) {}
    private static final List<Action> ACTIONS = List.of(
            new Action("", "Empty", "PAPER"),
            new Action("sbmenu", "SkyBlock Menu", "NETHER_STAR"), new Action("equipment", "Equipment", "DIAMOND_SWORD"),
            new Action("pets", "Pets", "BONE"), new Action("wardrobe", "Wardrobe", "LEATHER_CHESTPLATE"),
            new Action("loadout", "Loadouts", "ARMOR_STAND"), new Action("storage", "Storage", "CHEST"),
            new Action("ec", "Ender Chest", "ENDER_CHEST"), new Action("sacks", "Sacks", "BUNDLE"), new Action("accessorybag", "Accessory Bag", "GOLD_INGOT"),
            new Action("ah", "Auction House", "GOLD_BLOCK"), new Action("bz", "Bazaar", "EMERALD"),
            new Action("craft", "Crafting", "CRAFTING_TABLE"), new Action("recipes", "Recipe Book", "BOOK"),
            new Action("skills", "Skills", "EXPERIENCE_BOTTLE"), new Action("collection", "Collections", "PAINTING"),
            new Action("hotm", "Heart of the Mountain", "DIAMOND_PICKAXE"), new Action("hotf", "Heart of the Forest", "DIAMOND_AXE"),
            new Action("huntingbox", "Hunting Box", "LEAD"), new Action("quiver", "Quiver", "ARROW"),
            new Action("fishingbag", "Fishing Bag", "FISHING_ROD"), new Action("potionbag", "Potion Bag", "GLASS_BOTTLE"),
            new Action("quests", "Quest Log", "WRITABLE_BOOK"), new Action("warp", "Fast Travel", "COMPASS"),
            new Action("warp hub", "Warp: Hub", "GRASS_BLOCK"), new Action("warp island", "Warp: Island", "OAK_SAPLING"),
            new Action("warp garden", "Warp: Garden", "WHEAT"), new Action("warp dungeon_hub", "Warp: Dungeon Hub", "WITHER_SKELETON_SKULL"),
            new Action("warp forge", "Warp: Forge", "ANVIL"), new Action("warp basecamp", "Warp: Base Camp", "PACKED_ICE"),
            new Action("warp crystals", "Warp: Crystal Hollows", "AMETHYST_SHARD"), new Action("warp galatea", "Warp: Galatea", "MANGROVE_PROPAGULE"), new Action("warp torrhus", "Warp: Torrhus Canyon", "STRIPPED_MANGROVE_LOG"),
            new Action("warp end", "Warp: The End", "ENDER_EYE"), new Action("warp nether", "Warp: Crimson Isle", "NETHERRACK"),
            new Action("warp spider", "Warp: Spider's Den", "SPIDER_EYE"), new Action("warp park", "Warp: The Park", "OAK_LOG"));
    private static final int W = 24, H = 20, MENU_W = 176, MENU_H = 166;

    private final Map<String, ItemStack> icons = new HashMap<>();
    private int picking = -1;

    @Override public String id() { return "buttons"; }
    @Override public String name() { return "Inventory Buttons"; }

    /** Skyblocker has the same kind of buttons, so these start off when it's installed. */
    private static boolean on() {
        Boolean set = Config.INSTANCE.inventoryButtons;
        return set != null ? set : !FabricLoader.getInstance().isModLoaded("skyblocker");
    }

    /** Looked up by name, so a renamed item only changes one icon. */
    private static Item item(String name) {
        try { return (Item) Items.class.getField(name).get(null); }
        catch (ReflectiveOperationException | ClassCastException e) { return Items.NETHER_STAR; }
    }

    private static Action action(String command) {
        for (Action a : ACTIONS) if (a.command().equals(command)) return a;
        return new Action(command, "/" + command, "PAPER");
    }

    /** x and y of button i. */
    private static int[] at(Screen s, int i) {
        int height = MENU_H, width = ScreenSpot.width(s, MENU_W);
        if (s instanceof AbstractContainerScreen<?> c && !(s instanceof InventoryScreen)) height = 114 + Math.max(0, c.getMenu().slots.size() - 36) / 9 * 18;
        height = ScreenSpot.height(s, height);
        int left = ScreenSpot.left(s, width) + (width - MENU_W) / 2, top = ScreenSpot.top(s, height);
        // a big menu on a small screen: closer to the edge rather than off it
        return new int[] {left + i % 7 * (MENU_W - W) / 6, i < 7 ? Math.max(1, top - H - 2) : Math.min(s.height - H - 1, top + height + 2)};
    }

    @Override
    public void init() {
        while (Config.INSTANCE.buttons.size() < 14) Config.INSTANCE.buttons.add("");
        if (!Config.INSTANCE.sacksButton) {
            // once: gives Sacks a place. Equipment has its own slots beside your character now
            Config.INSTANCE.sacksButton = true;
            var b = Config.INSTANCE.buttons;
            int at = b.contains("sacks") ? -1 : b.contains("") ? b.indexOf("") : b.contains("equipment") ? b.indexOf("equipment") : 13;
            if (at >= 0) b.set(at, "sacks");
        }
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof InventoryScreen) && !(Config.INSTANCE.buttonsEverywhere && screen instanceof AbstractContainerScreen<?>)) return;
            if (shown()) for (int i = 0; i < 14; i++) net.fabricmc.fabric.api.client.screen.v1.Screens.getWidgets(screen).add(new NavButton(screen, i));
        });
    }

    /** A real button, so the game itself handles clicks, focus and drawing order. */
    private final class NavButton extends AbstractWidget {
        private final Screen screen;
        private final int index;

        NavButton(Screen screen, int index) {
            super(at(screen, index)[0], at(screen, index)[1], ButtonsModule.W, ButtonsModule.H, Component.literal(action(Config.INSTANCE.buttons.get(index)).label()));
            this.screen = screen;
            this.index = index;
            active = visible = !Config.INSTANCE.buttons.get(index).isEmpty();
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            String command = Config.INSTANCE.buttons.get(index);
            Containers.note("inventory button " + command);
            Commands.open(command);
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            // the inventory moves when the recipe book opens
            setX(at(screen, index)[0]);
            setY(at(screen, index)[1]);
            draw(g, index, getX(), getY(), isMouseOver(mouseX, mouseY), mouseX);
        }

        public boolean shouldTakeFocusAfterInteraction() { return false; }
        @Override protected void updateWidgetNarration(NarrationElementOutput out) {}
    }

    private static boolean shown() { return on() && !Config.INSTANCE.disabled.contains("buttons") && bazaarhelper.BazaarHelper.isOnSkyBlock(); }

    private void draw(GuiGraphicsExtractor g, int i, int x, int y, boolean hover, int mouseX) {
        Action a = action(Config.INSTANCE.buttons.get(i));
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, 0xFF0A0D14);
        g.fill(x, y, x + W, y + H, hover ? 0xFF2D3A4F : 0xFF1C2330);
        int edge = i < 7 ? y : y + H - 1;
        g.fill(x, edge, x + W, edge + 1, hover ? Ui.WHITE : Ui.ACCENT);
        g.item(icons.computeIfAbsent(a.command(), k -> new ItemStack(item(a.icon()))), x + 4, y + 2);
        if (!hover) return;
        var font = Minecraft.getInstance().font;
        int w = font.width(a.label()) + 10, left = Math.clamp(mouseX - w / 2, 2, Math.max(2, g.guiWidth() - w - 2));
        g.nextStratum();
        Panel.button(g, font, a.label(), left, i < 7 ? y - 16 : y + H + 3, w, 13, Ui.ACCENT, false);
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Buttons", ui -> {
            Config c = Config.INSTANCE;
            if (picking >= 0) {
                int slot = picking;
                ui.header((slot < 7 ? "Top button " : "Bottom button ") + (slot % 7 + 1));
                ui.button("Keep " + action(c.buttons.get(slot)).label(), "< BACK", () -> picking = -1);
                for (Action a : ACTIONS) ui.check(a.label(), a.command().equals(c.buttons.get(slot)), () -> { c.buttons.set(slot, a.command()); picking = -1; });
                return;
            }
            ui.header("Inventory buttons");
            ui.toggle("Show buttons around the inventory", on(), () -> c.inventoryButtons = !on());
            ui.toggle("Show them in every menu", c.buttonsEverywhere, () -> c.buttonsEverywhere = !c.buttonsEverywhere);
            ui.toggle("Equipment slots beside your character", c.equipmentSlots, () -> c.equipmentSlots = !c.equipmentSlots);
            if (!on() && FabricLoader.getInstance().isModLoaded("skyblocker"))
                ui.note("Off because Skyblocker has its own. Turn its Quick Navigation off first if you'd rather use these.");
            for (int i = 0; i < 14; i++) {
                int slot = i;
                if (i % 7 == 0) ui.header(i == 0 ? "Above, left to right" : "Below, left to right");
                ui.button(String.valueOf(i % 7 + 1), action(c.buttons.get(i)).label() + "  >", () -> picking = slot);
            }
        }));
    }
}
