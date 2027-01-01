package dev.everythingsb.features.upgrades;

import com.google.gson.*;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.features.ah.AccessoryModule;
import dev.everythingsb.features.attributes.AttributeModule;
import dev.everythingsb.features.essence.EssenceModule;
import dev.everythingsb.features.recipes.RecipeModule;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/** What to upgrade next for each skill, worked out from what your own menus have shown. Nothing to tick by hand. */
public class UpgradeModule implements Module {
    private static final class Skill {
        final List<String> tools = new ArrayList<>(), pets = new ArrayList<>();
        final Map<String, Double> stats = new LinkedHashMap<>();
        final Map<String, List<String>> enchants = new HashMap<>();
        String tree;
        boolean books;
    }
    private record Step(String title, String detail, double cost) {}
    private record Section(String title, List<Step> steps, String empty) {}
    private record Source(String title, String command) {}

    private static final List<Source> SOURCES = List.of(new Source("Equipment", "equipment"), new Source("Wardrobe", "wardrobe"),
            new Source("Accessory Bag", "accessorybag"), new Source("Pets", "pets"), new Source("Heart of the Mountain", "hotm"),
            new Source("Heart of the Forest", "hotf"), new Source("Attribute Menu", "huntingbox"),
            new Source("Ender Chest", "ec"), new Source("Backpack", "storage"));
    private static final Pattern PAGE = Pattern.compile("\\((\\d+)/(\\d+)\\)"), SLOT = Pattern.compile("Slot #?(\\d+)");
    private static final Map<String, String> WORN = new LinkedHashMap<>();
    static {
        String[][] all = {{"HELMET", "Helmet"}, {"CHESTPLATE", "Chestplate"}, {"LEGGINGS", "Leggings"}, {"BOOTS", "Boots"},
                {"NECKLACE", "Necklace"}, {"CLOAK", "Cloak"}, {"BELT", "Belt"}, {"GLOVES", "Gloves"}, {"BRACELET", "Gloves"}};
        for (String[] s : all) WORN.put(s[0], s[1]);
    }

    private final Map<String, Skill> skills = new LinkedHashMap<>();
    private final Map<String, Integer> caps = new HashMap<>();
    private JsonObject stars = new JsonObject();
    private List<Section> sections = List.of();
    private String shown = "";
    private long computed;
    private int ticks;

    @Override public String id() { return "upgrades"; }
    @Override public String name() { return "Upgrades"; }
    @Override public boolean canDisable() { return false; }

    private static BufferedReader file(String name) {
        return new BufferedReader(new InputStreamReader(Objects.requireNonNull(UpgradeModule.class.getResourceAsStream(name)), StandardCharsets.UTF_8));
    }

    @Override
    public void init() {
        try (var in = file("/upgrades.txt"); var ench = file("/enchants.txt"); var tables = file("/binscout/upgrades.json")) {
            Skill now = null;
            for (String l; (l = in.readLine()) != null; ) {
                if (l.isBlank() || l.startsWith("#")) continue;
                if (l.startsWith("[")) { skills.put(l.substring(1, l.indexOf(']')), now = new Skill()); continue; }
                String[] p = l.split(" ", 2), rest = p[1].split(" ");
                switch (p[0]) {
                    case "tools" -> now.tools.addAll(List.of(rest));
                    case "stats" -> { for (String s : rest) now.stats.put(s.split("=")[0], Double.parseDouble(s.split("=")[1])); }
                    case "tree" -> now.tree = p[1].trim();
                    case "pets" -> now.pets.addAll(List.of(p[1].split(",")));
                    case "books" -> now.books = true;
                    case "ench" -> now.enchants.put(rest[0], List.of(rest).subList(1, rest.length));
                    default -> {}
                }
            }
            ench.lines().filter(l -> !l.isBlank() && !l.startsWith("#")).forEach(l -> caps.put(l.split(" ")[0], Integer.parseInt(l.split(" ")[1])));
            stars = JsonParser.parseReader(tables).getAsJsonObject().getAsJsonObject("stars");
        } catch (Exception e) {
            System.err.println("[everythingsb] upgrade lists: " + e);
        }
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?> container)) return;
            String title = Stacks.clean(screen.getTitle().getString());
            if (!title.matches(".*(Accessory Bag|Pets|Wardrobe|Equipment|Loadout|Ender Chest|Backpack|Toolkit|Attribute Menu|Heart of the).*")) return;
            ScreenEvents.afterTick(screen).register(s -> {
                if (++ticks % 5 != 0) return;
                var slots = container.getMenu().slots;
                // the last 36 slots are your own inventory
                var menu = slots.stream().limit(Math.max(0, slots.size() - 36)).map(slot -> slot.getItem()).toList();
                if (menu.stream().allMatch(ItemStack::isEmpty)) return;
                menu.forEach(UpgradeModule::remember);
                seen(title);
            });
        });
    }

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

    private static void remember(ItemStack s) {
        if (s.isEmpty()) return;
        CompoundTag tag = Stacks.data(s);
        String id = tag.getStringOr("id", "");
        Market.Info info = Market.infos().get(id);
        if (info == null || info.category().equals("ACCESSORY")) return;
        Config.GearItem g = new Config.GearItem();
        g.id = id;
        g.name = Stacks.name(s);
        CompoundTag ench = tag.getCompoundOrEmpty("enchantments");
        for (String k : ench.keySet()) g.enchants.put(k, ench.getIntOr(k, 0));
        g.recomb = tag.getIntOr("rarity_upgrades", 0) > 0;
        g.potatoes = tag.getIntOr("hot_potato_count", 0);
        g.stars = Math.max(tag.getIntOr("upgrade_level", 0), tag.getIntOr("dungeon_item_level", 0));
        Config.INSTANCE.progress.gear.put(tag.getStringOr("uuid", id), g);
    }

    @Override
    public void tick(Minecraft mc) {
        if (++ticks % 40 != 0) return;
        mc.player.getInventory().getNonEquipmentItems().forEach(UpgradeModule::remember);
        for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND})
            remember(mc.player.getItemBySlot(slot));
    }

    private static double score(Skill s, Market.Info i) {
        return i.stats().entrySet().stream().mapToDouble(e -> s.stats.getOrDefault(e.getKey(), 0.0) * e.getValue()).sum();
    }

    /** Better items for one place, and what your current one is missing. */
    private void slot(Skill s, String label, Collection<String> categories, List<Step> better, List<Step> improve) {
        Config.GearItem mine = null;
        double now = 0;
        for (Config.GearItem g : Config.INSTANCE.progress.gear.values()) {
            Market.Info i = Market.infos().get(g.id);
            if (i == null || !categories.contains(i.category())) continue;
            double score = score(s, i);
            if (score > now) { now = score; mine = g; }
        }
        Market.Info cheap = null, value = null;
        double cheapCost = 0, valueCost = 0;
        for (Market.Info i : Market.infos().values()) {
            if (!categories.contains(i.category())) continue;
            double score = score(s, i);
            if (score <= now * 1.03 + 0.5) continue;
            double cost = RecipeModule.cheapest(i.id());
            if (cost <= 0) continue;
            if (cheap == null || cost < cheapCost) { cheap = i; cheapCost = cost; }
            if (value == null || (score - now) / cost > (score(s, value) - now) / valueCost) { value = i; valueCost = cost; }
        }
        for (Market.Info i : value == cheap || value == null ? Arrays.asList(cheap) : List.of(cheap, value)) {
            if (i == null) continue;
            better.add(new Step(label + ": " + i.name(), (mine == null ? "You have none that helps." : "You have " + mine.name + ".")
                    + " Adds " + gain(s, i, mine), i == cheap ? cheapCost : valueCost));
        }
        if (mine == null) return;
        String category = Market.infos().get(mine.id).category();
        List<String> want = s.enchants.getOrDefault(category, List.of());
        for (String e : want) {
            int level = mine.enchants.getOrDefault(e, 0), max = caps.getOrDefault(e, 0);
            if (level >= max) continue;
            double cost = Market.buy("ENCHANTMENT_" + e.toUpperCase() + "_" + max);
            improve.add(new Step(Market.title(e.replace("ultimate_", "").replace("magmarizer", "pyroclasm")) + " " + level + " > " + max, "On " + mine.name, cost));
        }
        boolean main = s.tools.contains(category) || s.books;
        if (main && !mine.recomb) improve.add(new Step("Recombobulate", mine.name, Market.buy("RECOMBOBULATOR_3000")));
        if (!s.books || !WORN.containsKey(category) && !s.tools.contains(category) || List.of("NECKLACE", "CLOAK", "BELT", "GLOVES", "BRACELET").contains(category)) return;
        if (mine.potatoes < 10) improve.add(new Step("Hot Potato Books " + mine.potatoes + " > 10", "On " + mine.name, Market.buy("HOT_POTATO_BOOK") * (10 - mine.potatoes)));
        else if (mine.potatoes < 15) improve.add(new Step("Fuming Potato Books " + (mine.potatoes - 10) + " > 5", "On " + mine.name, Market.buy("FUMING_POTATO_BOOK") * (15 - mine.potatoes)));
        if (stars.has(mine.id) && stars.getAsJsonArray(mine.id).size() > mine.stars) {
            double cost = 0;
            for (var e : stars.getAsJsonArray(mine.id).get(mine.stars).getAsJsonObject().entrySet())
                cost += (e.getKey().equals("SKYBLOCK_COIN") ? 1 : Market.buy(e.getKey())) * e.getValue().getAsDouble();
            improve.add(new Step("Star " + (mine.stars + 1), "On " + mine.name, cost));
        }
    }

    private static String gain(Skill s, Market.Info i, Config.GearItem mine) {
        Map<String, Double> old = mine == null ? Map.of() : Market.infos().get(mine.id).stats();
        List<String> out = new ArrayList<>();
        for (String stat : s.stats.keySet()) {
            double d = i.stats().getOrDefault(stat, 0.0) - old.getOrDefault(stat, 0.0);
            if (Math.abs(d) >= 0.5) out.add((d > 0 ? "+" : "") + Fmt.num(d) + " " + Market.title(stat));
        }
        return out.isEmpty() ? "a little of everything" : String.join(", ", out.subList(0, Math.min(3, out.size())));
    }

    private void compute(String name) {
        computed = System.currentTimeMillis();
        shown = name;
        Skill s = skills.get(name);
        List<Step> better = new ArrayList<>(), improve = new ArrayList<>(), tree = new ArrayList<>(), pets = new ArrayList<>(), account = new ArrayList<>();
        slot(s, "Tool", s.tools, better, improve);
        Map<String, List<String>> worn = new LinkedHashMap<>();
        WORN.forEach((category, label) -> worn.computeIfAbsent(label, k -> new ArrayList<>()).add(category));
        worn.forEach((label, categories) -> slot(s, label, categories, better, improve));
        if (s.tree != null) Config.INSTANCE.progress.trees.getOrDefault(s.tree, Map.of()).forEach((perk, p) -> {
            if (p.locked) tree.add(new Step(perk, "Locked. " + p.cost, 1e18));
            else if (p.level < p.max) tree.add(new Step(perk + " " + p.level + "/" + p.max, "Next: " + p.cost, amount(p.cost)));
        });
        for (String pet : s.pets) if (!Config.INSTANCE.ownedPets.contains(pet)) pets.add(new Step(pet, "Not in your Pets menu", Market.pet(pet)));
        AccessoryModule.next(3).forEach(o -> account.add(new Step(o.label(), "Accessory, +" + o.gain() + " power", o.cost())));
        AttributeModule.next(3).forEach(o -> account.add(new Step(o.label(), "Attribute, " + o.shards() + " shards", o.cost())));
        EssenceModule.next(3).forEach(o -> account.add(new Step(o.label(), String.format("%s shop, %,d essence", o.type(), o.essence()), o.cost())));
        Comparator<Step> order = Comparator.comparingDouble(x -> x.cost() <= 0 ? 1e17 : x.cost());
        for (var list : List.of(better, improve, tree, pets, account)) list.sort(order);
        List<Section> out = new ArrayList<>();
        out.add(new Section("Improve what you use", improve, Market.infos().isEmpty() ? "Loading item list..." : "Nothing left to add to the gear it has seen."));
        out.add(new Section("Better gear", better, "Nothing for sale beats what you have by base stats."));
        if (s.tree != null) out.add(new Section(s.tree.equals("HOTM") ? "Heart of the Mountain" : "Heart of the Forest", tree,
                Config.INSTANCE.progress.trees.containsKey(s.tree) ? "Every perk it has seen is maxed." : "Open the tree and scroll through every row."));
        out.add(new Section("Pets", pets, "You have every pet on this list."));
        out.add(new Section("Cheapest for your whole account", account, "Open your Accessory Bag, Attribute Menu and essence shops first."));
        sections = out;
    }

    /** The first number in "168,693 Forest Whispers". */
    private static double amount(String cost) {
        var m = Pattern.compile("([\\d,]+)").matcher(cost);
        return m.find() ? Pet.number(m.group(1)) : 1e16;
    }

    private static void sources(Ui ui) {
        var c = Config.INSTANCE;
        List<Source> todo = new ArrayList<>();
        for (Source s : SOURCES)
            if (c.seenPages.getOrDefault(s.title(), Set.of()).size() < Math.max(1, c.pageCounts.getOrDefault(s.title(), 1))) todo.add(s);
        ui.header("What it can see");
        ui.line("Inventory and armor", "AUTOMATIC", Ui.GREEN);
        ui.line("Menus opened", SOURCES.size() - todo.size() + "/" + SOURCES.size(), todo.isEmpty() ? Ui.GREEN : Ui.GOLD);
        for (Source s : todo) {
            int seen = c.seenPages.getOrDefault(s.title(), Set.of()).size();
            ui.button("Open " + s.title(), (seen == 0 ? "/" + s.command() : "PAGE " + seen + "/" + c.pageCounts.get(s.title())) + "  >", () -> {
                Minecraft.getInstance().gui.setScreen(null);
                Commands.send(s.command());
            });
        }
        if (!todo.isEmpty()) ui.note("Just open each menu and flip through its pages. Everything is read for you.");
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Upgrades", ui -> {
            var c = Config.INSTANCE;
            if (skills.isEmpty()) { ui.note("The upgrade list couldn't be read."); return; }
            List<String> names = List.copyOf(skills.keySet());
            String skill = skills.containsKey(c.upgradeSkill) ? c.upgradeSkill : names.getFirst();
            ui.button("Skill", skill + "  >", () -> c.upgradeSkill = names.get((names.indexOf(skill) + 1) % names.size()));
            sources(ui);
            if (!skill.equals(shown) || System.currentTimeMillis() - computed > 3000) compute(skill);
            for (Section s : sections) {
                ui.header(s.title());
                if (s.steps().isEmpty()) ui.note(s.empty());
                boolean tree = s.title().startsWith("Heart");
                for (Step step : s.steps().subList(0, Math.min(tree ? 40 : 8, s.steps().size())))
                    ui.card(step.title(), tree ? "" : step.cost() > 0 ? Fmt.num(step.cost()) : "no price", step.detail(),
                            tree && step.detail().startsWith("Locked") ? Ui.DIM : Ui.GOLD, -1);
            }
            ui.note("Cheapest first. Gear is compared by base stats from Hypixel's item list, so abilities, set bonuses and level requirements aren't counted.");
            ui.button("Forget everything detected", ">", () -> {
                c.owned.clear(); c.ownedPets.clear(); c.accessories.clear(); c.accessoryRarity.clear(); c.seenPages.clear(); c.pageCounts.clear();
                var slayers = c.progress.slayers;
                c.progress = new Config.Progress();
                c.progress.slayers = slayers;
            });
        }));
    }
}
