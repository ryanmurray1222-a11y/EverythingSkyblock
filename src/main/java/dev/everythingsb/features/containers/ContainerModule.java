package dev.everythingsb.features.containers;

import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Value button on chest menus, and previews of ender chest pages and backpacks in the Storage menu. */
public class ContainerModule implements Module {
    private static final Pattern PAGE = Pattern.compile("\\((\\d+)/\\d+\\)"), SLOT = Pattern.compile("Slot #?(\\d+)");
    private static final Pattern ENDER = Pattern.compile("Ender Chest (?:Page )?(\\d+)"), PACK = Pattern.compile("Backpack (?:Slot )?#?(\\d+)");
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("everythingsb_storage.json");

    /** The $ button: its size and how far below the menu's top edge it starts. */
    private static final int BUTTON = 11, BUTTON_Y = 4;

    private final Map<String, List<ItemStack>> storage = new HashMap<>();
    private JsonObject unread = new JsonObject();
    private final Set<String> changed = new HashSet<>();
    private boolean hovering;
    private String hoveredKey;
    private ItemStack hoveredStack = ItemStack.EMPTY;
    private int ticks;
    private double value;
    private long valuedAt;
    private String valuedTitle = "";

    @Override public String id() { return "containers"; }
    @Override public String name() { return "Container Value and Storage Preview"; }

    @Override
    public void init() {
        try { if (Files.exists(FILE)) unread = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject(); }
        catch (Exception e) { System.err.println("[everythingsb] storage file: " + e); }
        // the preview replaces the tooltip. Runs after every other mod, because they expect at least the name
        Identifier last = Identifier.fromNamespaceAndPath("everythingskyblock", "last");
        ItemTooltipCallback.EVENT.addPhaseOrdering(Event.DEFAULT_PHASE, last);
        ItemTooltipCallback.EVENT.register(last, (stack, context, type, lines) -> {
            if (hoveredKey != null && stack == hoveredStack) lines.clear();
        });
    }

    @Override
    public void tick(Minecraft mc) {
        if (mc.gui.screen() != null) return;
        hoveredKey = null;
        if (!changed.isEmpty()) save();
    }

    private static String key(String title) {
        Matcher page = PAGE.matcher(title), slot = SLOT.matcher(title);
        if (title.contains("Ender Chest") && page.find()) return "ender" + page.group(1);
        if (title.contains("Backpack") && slot.find()) return "pack" + slot.group(1);
        return null;
    }

    /** Storage is saved for each profile separately. */
    private String saved(String key) {
        String profile = Config.INSTANCE.profile;
        // storage saved before 5.1.0 goes to the first profile seen
        if (!profile.isEmpty()) for (String old : List.copyOf(unread.keySet()))
            if (!old.contains("/")) unread.add(profile + "/" + old, unread.remove(old));
        return profile.isEmpty() ? key : profile + "/" + key;
    }

    @Override
    public void menuTick(Containers.View v) {
        if (++ticks % 5 != 0) return;
        String key = key(v.title());
        if (key == null) return;
        key = saved(key);
        List<ItemStack> items = new ArrayList<>();
        // the first row is page buttons
        for (int i = 9; i < v.slots().size(); i++) items.add(v.slots().get(i).getItem().copy());
        if (items.stream().allMatch(ItemStack::isEmpty) && !storage.containsKey(key) && ticks % 20 != 0) return;
        storage.put(key, items);
        changed.add(key);
    }

    /** Which page or backpack this Storage menu icon opens. */
    private String icon(Containers.View v, ItemStack stack) {
        if (!v.title().contains("Storage") || stack.isEmpty()) return null;
        String name = Stacks.name(stack);
        Matcher e = ENDER.matcher(name), p = PACK.matcher(name);
        if (e.find()) return "ender" + e.group(1);
        if (p.find()) return "pack" + p.group(1);
        int at = v.indexOf(stack);
        return at >= 9 && at < 18 ? "ender" + (at - 8) : at >= 27 && at < 45 ? "pack" + (at - 26) : null;
    }

    private static boolean hasItems(Containers.View v) {
        // shops and lists, not things you have
        if (v.title().matches("(?i).*(auction|bazaar|recipe|accessory bag|shop|forge|heart of|attribute).*")) return false;
        return key(v.title()) != null || v.slots().stream().anyMatch(s -> !Stacks.id(s.getItem()).isEmpty());
    }

    /** Worth of everything in the menu, worked out twice a second. */
    private double total(Containers.View v) {
        long now = System.currentTimeMillis();
        if (now - valuedAt > 500 || !v.title().equals(valuedTitle)) {
            valuedAt = now;
            valuedTitle = v.title();
            value = v.slots().stream().mapToDouble(s -> s.getItem().isEmpty() ? 0 : Market.value(s.getItem())).sum();
        }
        return value;
    }

    /** The $ button sits on the menu's top border, near the right corner. Click it to hide the total, hover it for the list. */
    private static boolean overButton(Containers.View v, double x, double y) {
        int bx = v.left() + Containers.MENU_WIDTH - BUTTON - 5, by = v.top() + BUTTON_Y;
        return x >= bx && x < bx + BUTTON && y >= by && y < by + BUTTON;
    }

    @Override
    public boolean menuClick(Containers.View v, double x, double y, int button) {
        if (button != 0 || !overButton(v, x, y) || !hasItems(v)) return false;
        Config.INSTANCE.showContainerValue = !Config.INSTANCE.showContainerValue;
        Config.INSTANCE.save();
        return true;
    }

    private void drawButton(GuiGraphicsExtractor g, Containers.View v, int mx, int my) {
        int x = v.left() + Containers.MENU_WIDTH - BUTTON - 5, y = v.top() + BUTTON_Y;
        hovering = overButton(v, mx, my);
        boolean show = Config.INSTANCE.showContainerValue;
        int color = show ? Ui.GREEN : Ui.GOLD;
        g.fill(x - 1, y - 1, x + BUTTON + 1, y + BUTTON + 1, 0xFF0A0D14);
        g.fill(x, y, x + BUTTON, y + BUTTON, overButton(v, mx, my) ? 0xFF2D3A4F : 0xFF1C2330);
        g.fill(x, y, x + BUTTON, y + 1, color);
        var font = Minecraft.getInstance().font;
        g.text(font, "$", x + (BUTTON - font.width("$") + 1) / 2, y + 2, color, true);
        if (!show) return;
        String value = Fmt.num(total(v));
        int w = font.width(value) + 6;
        g.fill(x - w - 3, y - 1, x - 1, y + BUTTON + 1, 0xFF0A0D14);
        g.fill(x - w - 2, y, x - 2, y + BUTTON, 0xFF1C2330);
        g.text(font, value, x - w + 1, y + 2, Ui.GOLD, true);
    }

    @Override
    public void menuUnder(GuiGraphicsExtractor g, Containers.View v, int mx, int my) {
        if (hasItems(v)) drawButton(g, v, mx, my);
    }

    @Override
    public void menuOverlay(GuiGraphicsExtractor g, Containers.View v, ItemStack hovered, int mx, int my) {
        var font = Minecraft.getInstance().font;
        hoveredKey = null;
        if (!Config.INSTANCE.backpackPreview) return;
        String key = icon(v, hovered);
        if (key == null) return;
        List<ItemStack> items = items(saved(key));
        if (items == null) return;
        hoveredKey = key;
        hoveredStack = hovered;
        double value = items.stream().mapToDouble(Market::value).sum();
        int rows = Math.max(1, (items.size() + 8) / 9), w = 9 * 18 + 10, h = rows * 18 + 25;
        int x = Math.clamp(mx + 8, 2, Math.max(2, g.guiWidth() - w - 2)), y = my + 12;
        if (y + h > g.guiHeight() - 2) y = Math.max(2, my - h - 18);
        g.nextStratum();
        Panel.frame(g, x, y, w, h, Ui.PURPLE);
        g.text(font, (key.startsWith("ender") ? "ENDER CHEST " : "BACKPACK ") + key.replaceAll("\\D", ""), x + 5, y + 6, Ui.WHITE, true);
        String worth = Fmt.num(value);
        g.text(font, worth, x + w - 5 - font.width(worth), y + 6, Ui.GOLD, true);
        for (int i = 0; i < items.size(); i++) {
            int sx = x + 5 + i % 9 * 18, sy = y + 20 + i / 9 * 18;
            g.fill(sx, sy, sx + 17, sy + 17, 0xFF262D3B);
            if (items.get(i).isEmpty()) continue;
            g.item(items.get(i), sx, sy);
            g.itemDecorations(font, items.get(i), sx, sy);
        }
    }

    @Override
    public List<Panel.Spec> panels(Containers.View v) {
        if (!hovering || !hasItems(v)) return List.of();
        List<Tracker.Row> rows = new ArrayList<>();
        Map<String, double[]> totals = new HashMap<>();
        double total = 0;
        int unknown = 0;
        for (var slot : v.slots()) {
            ItemStack s = slot.getItem();
            if (s.isEmpty() || Stacks.id(s).isEmpty()) continue;
            double value = Market.value(s);
            if (value <= 0) { unknown++; continue; }
            total += value;
            double[] t = totals.computeIfAbsent(Stacks.name(s), k -> new double[2]);
            t[0] += s.getCount();
            t[1] += value;
        }
        rows.add(Tracker.Row.section("ITEM", "COUNT", "VALUE"));
        totals.entrySet().stream().sorted((a, b) -> Double.compare(b.getValue()[1], a.getValue()[1])).limit(12).forEach(e ->
                rows.add(Tracker.Row.stat(e.getKey(), Fmt.num(e.getValue()[0]), Fmt.num(e.getValue()[1]), Ui.GOLD)));
        if (totals.size() > 12) rows.add(Tracker.Row.tip((totals.size() - 12) + " more counted in the total"));
        if (unknown > 0) rows.add(Tracker.Row.tip(unknown + " items have no price"));
        rows.add(Tracker.Row.line());
        rows.add(Tracker.Row.value("Total", Fmt.num(total), Ui.GREEN));
        return List.of(new Panel.Spec("CONTAINER VALUE", "", Ui.ACCENT, rows));
    }

    /** Saved items are only readable once you're in a world. */
    private List<ItemStack> items(String key) {
        if (storage.containsKey(key) || !unread.has(key)) return storage.get(key);
        List<ItemStack> out = new ArrayList<>();
        try {
            var ops = Minecraft.getInstance().level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
            for (JsonElement e : unread.getAsJsonArray(key))
                out.add(e.isJsonObject() && e.getAsJsonObject().size() > 0
                        ? ItemStack.CODEC.parse(ops, e).result().orElse(ItemStack.EMPTY) : ItemStack.EMPTY);
        } catch (RuntimeException e) {
            unread.remove(key);
            return null;
        }
        storage.put(key, out);
        return out;
    }

    private void save() {
        if (Minecraft.getInstance().level == null) return;
        var ops = Minecraft.getInstance().level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        for (String key : changed) {
            JsonArray list = new JsonArray();
            for (ItemStack s : storage.get(key))
                list.add(s.isEmpty() ? new JsonObject() : ItemStack.CODEC.encodeStart(ops, s).result().orElseGet(JsonObject::new));
            unread.add(key, list);
        }
        changed.clear();
        try { Files.writeString(FILE, unread.toString()); }
        catch (Exception e) { System.err.println("[everythingsb] storage save: " + e); }
    }
}
