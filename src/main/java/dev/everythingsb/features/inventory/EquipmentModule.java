package dev.everythingsb.features.inventory;

import bazaarhelper.BazaarHelper;
import com.google.gson.*;
import com.mojang.serialization.JsonOps;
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
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.nio.file.*;
import java.util.*;

/**
 * Your necklace, cloak, belt and gloves to the right of your character, like armor on the left. Click one to open the equipment menu.
 * Hypixel only sends them in its menus, so they're remembered from the last time one was open.
 */
public class EquipmentModule implements Module {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("everythingsb_equipment.json");
    private static final String[] EMPTY = {"Necklace", "Cloak", "Belt", "Gloves"};
    /** Profile -> the four pieces. */
    private final Map<String, ItemStack[]> worn = new HashMap<>();
    private JsonObject saved = new JsonObject();
    private int ticks;

    @Override public String id() { return "equipment"; }
    @Override public String name() { return "Equipment beside your Character"; }

    private ItemStack[] worn() {
        String profile = Config.INSTANCE.profile;
        ItemStack[] now = worn.get(profile);
        if (now != null) return now;
        now = new ItemStack[] {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY};
        try {
            if (saved.has(profile)) {
                var ops = Minecraft.getInstance().level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
                JsonArray list = saved.getAsJsonArray(profile);
                for (int i = 0; i < 4; i++) if (list.get(i).getAsJsonObject().size() > 0)
                    now[i] = ItemStack.CODEC.parse(ops, list.get(i)).result().orElse(ItemStack.EMPTY);
            }
        } catch (RuntimeException e) { System.err.println("[everythingsb] equipment: " + e); }
        worn.put(profile, now);
        return now;
    }

    @Override
    public void init() {
        try { if (Files.exists(FILE)) saved = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject(); }
        catch (Exception e) { System.err.println("[everythingsb] equipment file: " + e); }
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof InventoryScreen) || !Config.INSTANCE.equipmentSlots || Config.INSTANCE.disabled.contains(id())
                    || !BazaarHelper.isOnSkyBlock() || FabricLoader.getInstance().isModLoaded("skyblocker")) return;
            for (int i = 0; i < 4; i++) net.fabricmc.fabric.api.client.screen.v1.Screens.getWidgets(screen).add(new Piece(screen, i));
        });
    }

    @Override
    public void menuTick(Containers.View v) {
        if (++ticks % 5 != 0) return;
        boolean stats = v.title().startsWith("Stats & Equipment") || v.title().matches(".*Equipment and Stats"), sets = v.title().matches("(\\(\\d/\\d\\) )?Equipment Sets");
        if (!stats && !sets) return;
        int column = 1;
        if (sets) {
            column = -1;
            // the set you wear has a lime dye under it
            for (int i = 36; i < Math.min(45, v.slots().size()); i++) if (String.valueOf(v.slots().get(i).getItem().getItem()).contains("lime_dye")) column = i % 9;
            if (column < 0) return;
        }
        List<ItemStack> found = new ArrayList<>();
        for (int i = column; i < v.slots().size() && found.size() < 4; i += 9) {
            ItemStack s = v.slots().get(i).getItem();
            String name = Stacks.name(s).toLowerCase(), item = String.valueOf(s.getItem());
            if (s.isEmpty() || item.contains("black_stained_glass_pane")) continue;
            found.add(name.startsWith("empty") || name.startsWith("slot ") || Stacks.id(s).isEmpty() ? ItemStack.EMPTY : s.copy());
        }
        if (found.size() < 4) return;
        ItemStack[] now = worn();
        boolean changed = false;
        for (int i = 0; i < 4; i++) {
            if (!Stacks.name(now[i]).equals(Stacks.name(found.get(i)))) changed = true;
            now[i] = found.get(i);
        }
        if (changed) save();
    }

    private void save() {
        if (Minecraft.getInstance().level == null) return;
        var ops = Minecraft.getInstance().level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        worn.forEach((profile, items) -> {
            JsonArray list = new JsonArray();
            for (ItemStack s : items) list.add(s.isEmpty() ? new JsonObject() : ItemStack.CODEC.encodeStart(ops, s).result().orElseGet(JsonObject::new));
            saved.add(profile, list);
        });
        try { Files.writeString(FILE, saved.toString()); }
        catch (Exception e) { System.err.println("[everythingsb] equipment save: " + e); }
    }

    private final class Piece extends AbstractWidget {
        private final Screen screen;
        private final int index;

        Piece(Screen screen, int index) {
            super(ScreenSpot.left(screen, 176) + 76, ScreenSpot.top(screen, 166) + 7 + index * 18, 18, 18, Component.literal(EMPTY[index]));
            this.screen = screen;
            this.index = index;
            active = true;
        }

        @Override public void onClick(MouseButtonEvent event, boolean doubleClick) { Commands.open("equipment"); }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            int x = ScreenSpot.left(screen, 176) + 76, y = ScreenSpot.top(screen, 166) + 7 + index * 18;
            setX(x);
            setY(y);
            // the same inset as the game's own slots
            g.fill(x, y, x + 18, y + 18, 0xFF8B8B8B);
            g.fill(x, y, x + 17, y + 1, 0xFF373737);
            g.fill(x, y, x + 1, y + 17, 0xFF373737);
            g.fill(x + 1, y + 17, x + 18, y + 18, 0xFFFFFFFF);
            g.fill(x + 17, y + 1, x + 18, y + 18, 0xFFFFFFFF);
            ItemStack s = worn()[index];
            var font = Minecraft.getInstance().font;
            if (s.isEmpty()) g.text(font, EMPTY[index].substring(0, 1), x + 6, y + 5, 0xFF5A5A5A, false);
            else { g.item(s, x + 1, y + 1); g.itemDecorations(font, s, x + 1, y + 1); }
            if (!isMouseOver(mouseX, mouseY)) return;
            g.fill(x + 1, y + 1, x + 17, y + 17, 0x60FFFFFF);
            if (s.isEmpty()) g.setComponentTooltipForNextFrame(font, List.of(Component.literal(EMPTY[index]), Component.literal("§7Open /equipment once to see yours here")), mouseX, mouseY);
            else g.setTooltipForNextFrame(font, s, mouseX, mouseY);
        }

        public boolean shouldTakeFocusAfterInteraction() { return false; }
        @Override protected void updateWidgetNarration(NarrationElementOutput out) {}
    }
}
