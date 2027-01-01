package dev.everythingsb.features.containers;

import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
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

    private final Map<String, List<ItemStack>> storage = new HashMap<>();
    private JsonObject unread = new JsonObject();
    private final Set<String> changed = new HashSet<>();
    private boolean showValue;
    private String hoveredKey;
    private ItemStack hoveredStack = ItemStack.EMPTY;
    private int ticks;

    @Override public String id() { return "containers"; }
    @Override public String name() { return "Container Value and Storage Preview"; }

    @Override
    public void init() {
        try { if (Files.exists(FILE)) unread = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject(); }
        catch (Exception e) { System.err.println("[everythingsb] storage file: " + e); }
        // the preview replaces the long tooltip, so only keep the name
        ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
            if (hoveredKey != null && stack == hoveredStack && lines.size() > 1) lines.subList(1, lines.size()).clear();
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

    @Override
    public void menuTick(Containers.View v) {
        if (++ticks % 5 != 0) return;
        String key = key(v.title());
        if (key == null) return;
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

    @Override
    public void menuOverlay(GuiGraphicsExtractor g, Containers.View v, ItemStack hovered, int mx, int my) {
        var font = Minecraft.getInstance().font;
        hoveredKey = null;
        if (!Config.INSTANCE.backpackPreview) return;
        String key = icon(v, hovered);
        if (key == null) return;
        List<ItemStack> items = items(key);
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
        if (key(v.title()) == null && v.slots().stream().noneMatch(s -> !Stacks.id(s.getItem()).isEmpty())) return List.of();
        // a small panel acts as the button, at the top right of the menu
        List<Tracker.Row> rows = new ArrayList<>();
        rows.add(Tracker.Row.value("Calculate value", showValue ? "HIDE" : "SHOW", Ui.GREEN).onClick(() -> showValue = !showValue));
        if (showValue) {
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
        }
        return List.of(new Panel.Spec("CONTAINER", "", Ui.ACCENT, rows));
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
