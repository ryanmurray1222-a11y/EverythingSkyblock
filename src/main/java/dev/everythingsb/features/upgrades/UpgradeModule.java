package dev.everythingsb.features.upgrades;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.features.fishing.FishingTracker;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/** Upgrade checklists for each skill, ticked automatically from gear the mod has seen. */
public class UpgradeModule implements Module {
    private record Entry(String label, Pattern match) {}
    private record Group(String type, String title, Pattern tool, List<Entry> entries, Map<String, Integer> enchants) {}

    private static final List<String> SKILLS = List.of("Mining", "Foraging", "Fishing", "Farming", "Slayers");
    private static final Pattern MENUS =
            Pattern.compile("(Accessory Bag|Pets|Wardrobe|Equipment|Ender Chest|Backpack|Your Bags|Toolkit|Attribute Menu)");
    /** A menu the mod has to see once: name in its title and the command that opens it. */
    private record Source(String title, String command) {}
    private static final List<Source> SOURCES = List.of(new Source("Accessory Bag", "accessorybag"),
            new Source("Pets", "pets"), new Source("Wardrobe", "wardrobe"),
            new Source("Equipment", "equipment"), new Source("Ender Chest", "ec"),
            new Source("Backpack", "storage"), new Source("Attribute Menu", ""));
    private static final Pattern PAGE = Pattern.compile("\\((\\d+)/(\\d+)\\)"), SLOT = Pattern.compile("Slot #?(\\d+)");

    private final Map<String, List<Group>> skills = new HashMap<>();
    private int ticks;

    @Override public String id() { return "upgrades"; }
    @Override public String name() { return "Upgrades"; }
    @Override public boolean canDisable() { return false; }

    @Override
    public void init() {
        load();
        Config c = Config.INSTANCE;
        if (!c.newBagReset) {
            // the November 2026 Accessory Bag also lists accessories you don't own, so start that list again
            c.newBagReset = true;
            c.accessories.clear();
            c.owned.clear();
        }
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?> container)
                    || !MENUS.matcher(screen.getTitle().getString()).find()) return;
            ScreenEvents.afterTick(screen).register(sc -> {
                var slots = container.getMenu().slots;
                // the last 36 slots are your own inventory
                boolean bag = screen.getTitle().getString().contains("Accessory Bag");
                var menu = slots.stream().limit(Math.max(0, slots.size() - 36)).map(slot -> slot.getItem()).toList();
                menu.stream().filter(s -> !bag || Stacks.ownedInBag(s)).forEach(UpgradeModule::remember);
                if (menu.stream().anyMatch(s -> !s.isEmpty())) seen(screen.getTitle().getString());
            });
        });
    }

    private void load() {
        try (var in = new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(getClass().getResourceAsStream("/upgrades.txt")), StandardCharsets.UTF_8))) {
            List<Group> current = null;
            for (String line; (line = in.readLine()) != null; ) {
                if (line.isBlank() || line.startsWith("#")) continue;
                if (line.startsWith("[")) {
                    current = new ArrayList<>();
                    skills.put(line.substring(1, line.indexOf(']')), current);
                    continue;
                }
                int space = line.indexOf(' '), colon = line.indexOf(": ");
                String type = line.substring(0, space), title = line.substring(space + 1, colon), rest = line.substring(colon + 2);
                Pattern tool = null;
                List<Entry> entries = new ArrayList<>();
                Map<String, Integer> enchants = new LinkedHashMap<>();
                if (type.equals("ench")) {
                    tool = Pattern.compile(title.substring(title.indexOf('@') + 1));
                    title = title.substring(0, title.indexOf('@')).trim();
                    for (String e : rest.split(" ")) {
                        String[] p = e.split("=");
                        enchants.put(p[0], Integer.parseInt(p[1]));
                    }
                } else {
                    for (String e : rest.split(type.equals("ladder") ? " > " : " \\| ")) {
                        int eq = e.indexOf('=');
                        String label = eq < 0 ? e : e.substring(0, eq);
                        entries.add(new Entry(label, Pattern.compile(eq < 0 ? "\\b" + Pattern.quote(label) + "(?!\\w)" : e.substring(eq + 1))));
                    }
                }
                current.add(new Group(type, title, tool, entries, enchants));
            }
        } catch (Exception e) {
            System.err.println("[everythingsb] upgrades.txt: " + e);
        }
    }

    /** Ticks off the page of a menu that's open. */
    private static void seen(String title) {
        var c = Config.INSTANCE;
        for (Source s : SOURCES) {
            if (!title.contains(s.title())) continue;
            var page = PAGE.matcher(title);
            var slot = SLOT.matcher(title);
            int n = 1;
            if (page.find()) {
                n = Integer.parseInt(page.group(1));
                c.pageCounts.put(s.title(), Integer.parseInt(page.group(2)));
            } else if (slot.find()) n = Integer.parseInt(slot.group(1));
            c.seenPages.computeIfAbsent(s.title(), k -> new HashSet<>()).add(n);
        }
    }

    /** What still has to be opened before the list is right. */
    private static void sources(Ui ui) {
        var c = Config.INSTANCE;
        ui.header("Item detection");
        ui.line("Inventory, armor and drill parts", "AUTOMATIC", Ui.GREEN);
        for (Source s : SOURCES) {
            int seen = c.seenPages.getOrDefault(s.title(), Set.of()).size(), all = Math.max(1, c.pageCounts.getOrDefault(s.title(), 1));
            if (seen >= all) { ui.line(s.title(), s.title().equals("Backpack") ? seen + " OPENED" : "DONE", Ui.GREEN); continue; }
            String todo = seen == 0 ? "OPEN ONCE" : "PAGE " + seen + "/" + all;
            if (s.command().isEmpty()) ui.line(s.title() + " (from /huntingbox)", todo, Ui.GOLD);
            else ui.button("Open " + s.title(), todo + "  >", () -> {
                Minecraft.getInstance().gui.setScreen(null);
                Commands.send(s.command());
            });
        }
        ui.note("Flip through every page of each menu, and open each backpack once. Anything not marked DONE still needs it.");
    }

    /** Parts and boosts that are stored inside an item. */
    private static void rememberParts(ItemStack stack) {
        CompoundTag tag = Stacks.data(stack);
        var owned = Config.INSTANCE.owned;
        for (String key : new String[] {"drill_part_engine", "drill_part_fuel_tank", "drill_part_upgrade_module"}) {
            String part = tag.getStringOr(key, "");
            if (!part.isEmpty()) owned.add(Market.name(part.toUpperCase()));
        }
        for (String key : new String[] {"hook", "line", "sinker"}) {
            String part = tag.getCompoundOrEmpty(key).getStringOr("part", "");
            if (!part.isEmpty()) owned.add(Market.name(part.toUpperCase()));
        }
        if (tag.getIntOr("rarity_upgrades", 0) > 0) owned.add("Recombobulator 3000 on gear");
        if (tag.getIntOr("farming_for_dummies_count", 0) > 0) owned.add("Farming for Dummies on tool");
        if (tag.getStringOr("id", "").contains("DRILL") && !tag.getCompoundOrEmpty("gems").isEmpty())
            owned.add("Gemstones slotted in drill and armor");
    }

    private static void remember(ItemStack stack) {
        if (stack.isEmpty()) return;
        String name = Pet.clean(stack.getHoverName().getString().replaceAll("§.", ""))
                .replaceAll("^\\[Lvl \\d+]\\s*", "");
        Config.INSTANCE.owned.add(name);
        rememberParts(stack);
    }

    @Override
    public void tick(Minecraft mc) {
        if (++ticks % 40 != 0) return;
        mc.player.getInventory().getNonEquipmentItems().forEach(UpgradeModule::remember);
        for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
                EquipmentSlot.FEET, EquipmentSlot.OFFHAND}) remember(mc.player.getItemBySlot(slot));
    }

    /** Pet lines only look at your pets, so "Slug" isn't ticked by Slug Boots. */
    private static boolean has(String skill, boolean pets, Entry e) {
        var c = Config.INSTANCE;
        if (c.ticked.contains(skill + ":" + e.label())) return true;
        return pets ? c.ownedPets.stream().anyMatch(n -> e.match().matcher(n).matches())
                : c.owned.stream().anyMatch(n -> e.match().matcher(n).find());
    }

    private static void toggle(String skill, Entry e) {
        var ticked = Config.INSTANCE.ticked;
        if (!ticked.remove(skill + ":" + e.label())) ticked.add(skill + ":" + e.label());
    }

    private static void enchants(Ui ui, Group g) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        ItemStack tool = ItemStack.EMPTY;
        for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
            if (!g.tool().matcher(s.getHoverName().getString()).find()) continue;
            if (tool.isEmpty() || s == player.getMainHandItem()) tool = s;
        }
        if (tool.isEmpty()) { ui.note("Put the tool in your inventory to check its enchants."); return; }
        var data = tool.get(DataComponents.CUSTOM_DATA);
        CompoundTag have = data == null ? new CompoundTag() : data.copyTag().getCompoundOrEmpty("enchantments");
        List<String> missing = new ArrayList<>();
        g.enchants().forEach((key, max) -> {
            int level = 0;
            // a key ending in _ matches any enchant starting with it, such as turbo_wheat
            for (String k : have.keySet())
                if (k.equals(key) || key.endsWith("_") && k.startsWith(key)) level = Math.max(level, have.getIntOr(k, 0));
            if (level < max) missing.add((key.endsWith("_") ? key + "crop" : key).replace('_', ' ') + " " + level + " >> " + max);
        });
        ui.card(tool.getHoverName().getString().replaceAll("§.", ""), missing.isEmpty() ? "DONE" : missing.size() + " to do",
                missing.isEmpty() ? "All listed enchants are at the target level." : String.join(", ", missing),
                missing.isEmpty() ? Ui.GREEN : Ui.GOLD, -1);
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Upgrades", ui -> {
            var c = Config.INSTANCE;
            String skill = SKILLS.contains(c.upgradeSkill) ? c.upgradeSkill : "Mining";
            ui.button("Skill", skill + "  >", () -> c.upgradeSkill = SKILLS.get((SKILLS.indexOf(skill) + 1) % SKILLS.size()));
            sources(ui);
            ui.note("Click a line below to tick things the mod can't see, such as HOTM perks or potions.");
            if (skill.equals("Fishing")) FishingTracker.gearCards(ui);
            for (Group g : skills.getOrDefault(skill, List.of())) {
                if (g.type().equals("ench")) {
                    ui.header(g.title());
                    enchants(ui, g);
                    continue;
                }
                boolean ladder = g.type().equals("ladder"), pets = g.title().equals("Pets");
                int best = -1;
                for (int i = 0; i < g.entries().size(); i++) if (has(skill, pets, g.entries().get(i))) best = i;
                ui.header(g.title());
                if (ladder) ui.card(best == g.entries().size() - 1 ? "Maxed" : "Next: " + g.entries().get(best + 1).label(),
                        "", best < 0 ? "Nothing from this list found yet." : "You have: " + g.entries().get(best).label(),
                        best == g.entries().size() - 1 ? Ui.GREEN : Ui.GOLD, -1);
                for (int i = 0; i < g.entries().size(); i++) {
                    Entry e = g.entries().get(i);
                    ui.check(e.label(), has(skill, pets, e) || ladder && i < best, () -> toggle(skill, e));
                }
            }
            ui.button("Forget detected gear", ">", () -> { c.owned.clear(); c.ownedPets.clear(); c.accessories.clear(); c.accessoryRarity.clear(); c.seenPages.clear(); c.pageCounts.clear(); });
        }));
    }
}
