package dev.everythingsb.features.inventory;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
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
            new Action("ec", "Ender Chest", "ENDER_CHEST"), new Action("accessorybag", "Accessory Bag", "GOLD_INGOT"),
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
            new Action("warp crystals", "Warp: Crystal Hollows", "AMETHYST_SHARD"), new Action("warp galatea", "Warp: Galatea", "MANGROVE_PROPAGULE"),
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
        int left = ScreenSpot.left(s, MENU_W), top = ScreenSpot.top(s, MENU_H);
        return new int[] {left + i % 7 * (MENU_W - W) / 6, i < 7 ? top - H - 2 : top + MENU_H + 2};
    }

    private static int over(Screen s, double x, double y) {
        for (int i = 0; i < 14; i++) {
            int[] p = at(s, i);
            if (!Config.INSTANCE.buttons.get(i).isEmpty() && x >= p[0] && x < p[0] + W && y >= p[1] && y < p[1] + H) return i;
        }
        return -1;
    }

    @Override
    public void init() {
        while (Config.INSTANCE.buttons.size() < 14) Config.INSTANCE.buttons.add("");
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof InventoryScreen)) return;
            down = true;
            // drawn with the menu, so item descriptions cover the buttons
            boolean[] drawn = new boolean[1];
            ScreenEvents.afterForeground(screen).register((s, g, mouseX, mouseY, delta) -> { drawn[0] = true; if (shown()) draw(g, s, mouseX, mouseY); });
            ScreenEvents.afterExtract(screen).register((s, g, mouseX, mouseY, delta) -> {
                if (!drawn[0] && shown()) draw(g, s, mouseX, mouseY);
                drawn[0] = false;
            });
            ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> !click(s, event, "event"));
        });
    }

    /** Returns true if a button was clicked. Also called by ContainerScreenMixin, if the event didn't arrive. */
    public static boolean click(Screen s, MouseButtonEvent event, String from) {
        int i = s instanceof InventoryScreen && shown() && event.button() == 0 ? over(s, event.x(), event.y()) : -1;
        if (i < 0) return false;
        press(i, from);
        return true;
    }

    private static long pressedAt;

    private static void press(int i, String from) {
        if (System.currentTimeMillis() - pressedAt < 300) return;
        pressedAt = System.currentTimeMillis();
        Containers.note(from + " inventory button " + Config.INSTANCE.buttons.get(i));
        Commands.leave(Config.INSTANCE.buttons.get(i));
    }

    /** Was the mouse button down last frame? Starts true, so holding it while opening the inventory does nothing. */
    private boolean down = true;

    private static boolean shown() { return on() && !Config.INSTANCE.disabled.contains("buttons") && bazaarhelper.BazaarHelper.isOnSkyBlock(); }

    private void draw(GuiGraphicsExtractor g, Screen s, int mouseX, int mouseY) {
        var font = Minecraft.getInstance().font;
        int hover = over(s, mouseX, mouseY);
        // looks at the mouse itself too, because another mod can keep the click from ever arriving here
        boolean now = Minecraft.getInstance().mouseHandler.isLeftPressed();
        if (now && !down && hover >= 0) press(hover, "mouse");
        down = now;
        for (int i = 0; i < 14; i++) {
            Action a = action(Config.INSTANCE.buttons.get(i));
            if (a.command().isEmpty()) continue;
            int[] p = at(s, i);
            g.fill(p[0] - 1, p[1] - 1, p[0] + W + 1, p[1] + H + 1, 0xFF0A0D14);
            g.fill(p[0], p[1], p[0] + W, p[1] + H, i == hover ? 0xFF2D3A4F : 0xFF1C2330);
            int edge = i < 7 ? p[1] : p[1] + H - 1;
            g.fill(p[0], edge, p[0] + W, edge + 1, i == hover ? Ui.WHITE : Ui.ACCENT);
            g.item(icons.computeIfAbsent(a.command(), k -> new ItemStack(item(a.icon()))), p[0] + 4, p[1] + 2);
        }
        if (hover < 0) return;
        String label = action(Config.INSTANCE.buttons.get(hover)).label();
        int w = font.width(label) + 10, x = Math.clamp(mouseX - w / 2, 2, Math.max(2, g.guiWidth() - w - 2));
        g.nextStratum();
        Panel.button(g, font, label, x, hover < 7 ? at(s, hover)[1] - 16 : at(s, hover)[1] + H + 3, w, 13, Ui.ACCENT, false);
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
