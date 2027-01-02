package dev.everythingsb.features.hunting;

import bazaarhelper.BazaarData;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.features.dungeon.Draw;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Hunting anywhere: shards, profit, and which mobs near you are worth catching. In the Critter Safari also what to look for next. */
public class HuntingModule implements Module, Tracker {
    private static final Pattern TOOL = Pattern.compile("(?i)\\b(lasso|fishing net|black hole|huntaxe|critter capsule|huntrap|salts?)\\b"),
            THROW = Pattern.compile("You threw a Critter Capsule at the (.+?)!"), ESCAPE = Pattern.compile("The (.+?) escaped your Critter Capsule!"),
            CAUGHT = Pattern.compile("You caught an? (.+?) and gained"), TAG = Pattern.compile("^(?:\\W*\\[Lv\\.?\\s?\\d+]\\W*)?(.+?)(?:\\s+[\\d,.]+[kKmMbB]?(?:/[\\d,.]+[kKmMbB]?)?\\s*❤.*)?$");
    private static final int FAR = 64;

    private record Target(Entity entity, String name, double price, int color) {}

    private final Map<String, Long> shards = new LinkedHashMap<>();
    private final SkillXp xp = new SkillXp("Hunting");
    private List<Target> targets = List.of();
    /** This Safari: critters caught, and misses on each since its last catch. */
    private final Map<String, Integer> caught = new LinkedHashMap<>(), missed = new HashMap<>();
    private boolean inSafari, paused, drawing = true;
    private int capsules = -1, thrown, ticks;
    private long workedAt, toolAt, activeMs, lastTick, warpedAt;

    @Override public String id() { return "hunting"; }
    @Override public String name() { return "Hunting and Safari Helper"; }

    private static boolean safari() { return Place.area.contains("Safari") || Place.board.stream().anyMatch(l -> l.contains("Critter Safari")); }

    /** What one shard of this mob sells for, or 0 if it has none. */
    private static double price(String mob) {
        String id = Shards.id(mob);
        return BazaarData.product(id) == null ? 0 : Market.sell(id);
    }

    @Override
    public void init() {
        LevelExtractionEvents.END_EXTRACTION.register(context -> {
            if (!drawing || !Config.INSTANCE.huntBoxes || targets.isEmpty()) return;
            try (var ignored = context.levelRenderer().collectPerFrameRenderThreadGizmos()) {
                draw(context.deltaTracker().getGameTimeDeltaPartialTick(false));
            } catch (Exception e) {
                drawing = false;
                System.err.println("[everythingsb] hunting boxes: " + e);
            }
        });
    }

    private void draw(float partial) {
        if (Config.INSTANCE.disabled.contains(id())) return;
        for (Target t : targets) {
            if (t.entity().isRemoved()) continue;
            Vec3 at = t.entity().getPosition(partial);
            // a name tag floats above the mob it belongs to
            double top = at.y + 0.2, half = 0.5;
            Draw.box(at.x - half, top - 1.4, at.z - half, at.x + half, top, at.z + half, t.color());
            Gizmos.billboardTextOverBlock(t.name() + (t.price() > 0 ? " " + Fmt.num(t.price()) : ""), BlockPos.containing(at.x, top, at.z), 1, t.color(), 0.5f).setAlwaysOnTop();
        }
    }

    @Override
    public void tick(Minecraft mc) {
        long now = System.currentTimeMillis(), elapsed = Math.min(1000, now - lastTick);
        lastTick = now;
        boolean safari = safari();
        if (safari != inSafari) {
            inSafari = safari;
            if (safari) { caught.clear(); missed.clear(); thrown = 0; }
        }
        ItemStack held = mc.player.getMainHandItem();
        if (!held.isEmpty() && TOOL.matcher(Stacks.name(held)).find()) toolAt = now;
        if (working() && !paused) activeMs += elapsed;
        if (++ticks % 20 == 0) xp.tab(Place.tab, !working() || paused);
        if (ticks % 10 != 0) return;
        if (safari) {
            int n = 0;
            for (ItemStack s : mc.player.getInventory().getNonEquipmentItems()) if (!s.isEmpty() && Stacks.name(s).contains("Critter Capsule")) n += s.getCount();
            capsules = n;
        } else capsules = -1;
        look(mc, safari);
    }

    /** Mobs with a name tag that have a shard. Prices come from the bazaar, so new mobs work by themselves. */
    private void look(Minecraft mc, boolean safari) {
        if (!safari && System.currentTimeMillis() - toolAt > 20_000) { targets = List.of(); return; }
        List<Target> out = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e == mc.player || e.getCustomName() == null || e.distanceTo(mc.player) > FAR) continue;
            Matcher m = TAG.matcher(Stacks.clean(e.getCustomName().getString()));
            if (!m.find()) continue;
            String name = m.group(1).replaceAll("^[^A-Za-z]+|[^A-Za-z]+$", "").replaceFirst("(?i)^sparkling ", "");
            Critters.Critter c = safari ? Critters.get(name) : null;
            if (c == null && name.split(" ").length > 4) continue;
            double price = name.isEmpty() ? 0 : price(name);
            boolean sparkling = m.group(1).toLowerCase().contains("sparkling");
            if (c == null && !sparkling && price < Math.max(1, Config.INSTANCE.huntMinimum)) continue;
            // one tag for each mob: the other stands around it only show its health or traits
            if (out.stream().anyMatch(t -> t.name().equals(name) && t.entity().distanceTo(e) < 0.6)) continue;
            out.add(new Target(e, sparkling ? "SPARKLING " + name : name, price, sparkling ? 0xFFFFFF55 : c != null ? c.rarity().color : price >= 50_000 ? Ui.GOLD : Ui.GREEN));
        }
        out.sort(Comparator.comparingDouble((Target t) -> -worth(t)).thenComparingDouble(t -> t.entity().distanceTo(mc.player)));
        targets = out;
    }

    /** Coins for each capsule in the Safari, where those run out. Just the price anywhere else. */
    private double worth(Target t) {
        if (t.name().startsWith("SPARKLING")) return 1e12;
        Critters.Critter c = inSafari ? Critters.get(t.name()) : null;
        return c == null ? t.price() : t.price() / c.rarity().throwsLeft(missed.getOrDefault(c.name(), 0));
    }

    @Override
    public void chat(Component message, boolean overlay) {
        String text = Stacks.clean(message.getString());
        if (overlay) {
            if (xp.bar(text, paused)) workedAt = System.currentTimeMillis();
            return;
        }
        Matcher m = THROW.matcher(text);
        if (m.find()) { thrown++; workedAt = System.currentTimeMillis(); return; }
        m = ESCAPE.matcher(text);
        if (m.find()) { Critters.Critter c = Critters.get(m.group(1)); if (c != null) missed.merge(c.name(), 1, Integer::sum); return; }
        Map<String, Integer> got = Shards.read(text);
        if (got.isEmpty()) return;
        // tree gifts, slayers and bosses have trackers of their own
        if (!inSafari && System.currentTimeMillis() - toolAt > 60_000) return;
        workedAt = System.currentTimeMillis();
        if (!paused) got.forEach((id, n) -> shards.merge(id, (long) n, Long::sum));
        m = CAUGHT.matcher(text);
        for (String id : got.keySet()) {
            String name = m.find(0) ? m.group(1) : Fmt.title(id).replaceFirst(" Shard$", "");
            Critters.Critter c = Critters.get(name);
            if (c == null) continue;
            caught.merge(c.name(), 1, Integer::sum);
            missed.remove(c.name());
            Config.INSTANCE.critters.merge(c.name(), 1, Integer::sum);
            if (c.biome().equals("Icy") && !c.name().equals("Wumpa") && missing("Icy").stream().allMatch(x -> x.name().equals("Wumpa")) && !caught.containsKey("Wumpa"))
                Commands.say("§bEvery other Icy critter is caught, so the §6Wumpa §bcan appear now. Look in the Polaris cave.");
        }
    }

    private List<Critters.Critter> missing(String biome) { return Critters.ALL.stream().filter(c -> c.biome().equals(biome) && !caught.containsKey(c.name())).toList(); }

    /** The biome with the most critters around you, or where you caught the last one. */
    private String biome() {
        Map<String, Integer> near = new HashMap<>();
        for (Target t : targets) { Critters.Critter c = Critters.get(t.name()); if (c != null) near.merge(c.biome(), 1, Integer::sum); }
        for (String l : Place.board) for (String b : Critters.BIOMES) if (l.contains(b)) return b;
        return near.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey)
                .orElseGet(() -> caught.isEmpty() ? null : Critters.get(new ArrayList<>(caught.keySet()).getLast()).biome());
    }

    private boolean working() { return inSafari || System.currentTimeMillis() - workedAt < 60_000 && workedAt > warpedAt; }
    private double value() { return shards.entrySet().stream().mapToDouble(e -> Math.max(0, Market.worth(e.getKey())) * e.getValue()).sum(); }
    private double perHour(double v) { return activeMs < 60_000 ? 0 : v / (activeMs / 3_600_000.0); }

    @Override public String trackerTitle() { return inSafari ? "Critter Safari" : "Hunting"; }
    @Override public String headerText() { return Fmt.time(activeMs); }
    @Override public Config.HudPos hudPos() { return Config.INSTANCE.huntingHud; }
    @Override public boolean showing() { return working(); }
    @Override public boolean recent() { return working() || paused; }
    @Override public long workedAt() { return inSafari ? System.currentTimeMillis() : workedAt; }
    @Override public boolean paused() { return paused; }
    @Override public void togglePause() { paused = !paused; }
    @Override public void warped() { warpedAt = System.currentTimeMillis(); }
    @Override public void resetTracker() { shards.clear(); xp.reset(); activeMs = 0; }
    @Override public void newLobby() { resetTracker(); paused = false; targets = List.of(); }

    @Override
    public List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        long count = shards.values().stream().mapToLong(n -> n).sum();
        rows.add(Row.section("SESSION", "TOTAL", "PER HOUR"));
        rows.add(Row.stat("Shards", Fmt.num(count), Fmt.num(perHour(count)), Ui.WHITE));
        rows.add(Row.stat("Hunting XP", Fmt.num(xp.gained()), Fmt.num(perHour(xp.gained())), Ui.ACCENT));
        rows.add(Row.stat("Profit", Fmt.num(value()), Fmt.num(perHour(value())), Ui.GOLD));
        xp.rows(rows, activeMs);
        if (inSafari) safariRows(rows);
        if (!targets.isEmpty()) {
            rows.add(Row.line());
            rows.add(Row.section(inSafari ? "THROW AT" : "NEAR YOU", inSafari ? "CHANCE" : "SHARD", "AWAY"));
            var player = Minecraft.getInstance().player;
            Set<String> named = new HashSet<>();
            for (Target t : targets) {
                if (named.size() >= 5 || !named.add(t.name())) continue;
                Critters.Critter c = Critters.get(t.name());
                int tries = c == null ? 0 : missed.getOrDefault(c.name(), 0);
                String mid = !inSafari || c == null ? Fmt.num(t.price()) : tries + 1 >= c.rarity().sure ? "sure" : c.rarity().chance + "%";
                rows.add(Row.stat(t.name(), mid, Math.round(t.entity().distanceTo(player)) + "m", t.color()));
            }
        }
        if (!shards.isEmpty()) {
            rows.add(Row.line());
            rows.add(Row.section("SHARDS", "COUNT", "VALUE"));
            shards.entrySet().stream().sorted(Comparator.comparingDouble(e -> -Market.worth(e.getKey()) * e.getValue())).limit(MAX_ITEMS)
                    .forEach(e -> rows.add(Row.stat(Fmt.title(e.getKey()).replaceFirst(" Shard$", ""), Fmt.num(e.getValue()), Fmt.num(Market.worth(e.getKey()) * e.getValue()), Ui.GOLD)));
        }
        return rows;
    }

    private void safariRows(List<Row> rows) {
        rows.add(Row.line());
        if (capsules >= 0) rows.add(Row.stat("Capsules left", String.valueOf(capsules), thrown + " thrown", capsules <= 5 ? Ui.RED : Ui.WHITE));
        rows.add(Row.stat("Critters this visit", caught.size() + "/" + Critters.ALL.size(), "", Ui.GREEN));
        String here = biome();
        for (String b : Critters.BIOMES) {
            int all = (int) Critters.ALL.stream().filter(c -> c.biome().equals(b)).count(), done = all - missing(b).size();
            rows.add(Row.bar((b.equals(here) ? "§l" : "") + b, done + "/" + all, done == all ? Ui.GREEN : b.equals(here) ? Ui.GOLD : Ui.BLUE, done / (float) all));
        }
        if (here == null || !Config.INSTANCE.huntTips) return;
        // most coins for each capsule first
        List<Critters.Critter> next = missing(here).stream().filter(c -> !c.name().equals("Wumpa") || missing("Icy").size() == 1)
                .sorted(Comparator.comparingDouble(c -> -price(c.name()) / c.rarity().throwsLeft(0))).limit(3).toList();
        if (next.isEmpty()) { rows.add(Row.tip(here + " is done. Go to another biome")); return; }
        rows.add(Row.section("FIND NEXT", null, null));
        for (Critters.Critter c : next) rows.add(Row.tip("§f" + c.name() + "§r: " + c.how()));
    }

    @Override
    public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) { node.executes(c -> { Menu.open("Hunting"); return 1; }); }

    private static final int[] MINIMUMS = {0, 1000, 5000, 20_000, 50_000, 100_000};

    @Override
    public List<Page> pages() {
        Config c = Config.INSTANCE;
        return List.of(new Page("Hunting", ui -> {
            ui.header("Hunting helper");
            ui.toggle("Boxes around mobs worth hunting", c.huntBoxes, () -> c.huntBoxes = !c.huntBoxes);
            ui.button("Smallest shard price for a box", c.huntMinimum == 0 ? "ANY" : Fmt.num(c.huntMinimum), () -> {
                int at = 0;
                for (int i = 0; i < MINIMUMS.length; i++) if (MINIMUMS[i] == c.huntMinimum) at = i;
                c.huntMinimum = MINIMUMS[(at + 1) % MINIMUMS.length];
            });
            ui.toggle("What to find next in the Safari", c.huntTips, () -> c.huntTips = !c.huntTips);
            ui.button("Start a new session", "RESET", this::resetTracker);
            ui.note("Hold a lasso, fishing net, black hole, huntaxe, salt or capsules. Mobs whose shard sells for enough get a box with the price.");
            ui.header("This session");
            ui.card("Profit", Fmt.num(perHour(value())) + "/h", Fmt.num(value()) + " from " + shards.values().stream().mapToLong(n -> n).sum() + " shards in " + activeMs / 60_000 + " minutes", Ui.GOLD, -1);
            ui.header("How to hunt");
            ui.note("Forest mobs: throw a lasso and reel in while the bar is right. Water mobs: hit them with a fishing net. Combat mobs: a black hole, or kill them with a salt active for a chance at the shard.");
            ui.note("Shards go to your Hunting Box. Duplicates level up the attribute, or fuse them into rarer ones. The Shard Prices tab shows what sells.");
        }), new Page("Critters", ui -> {
            ui.header("Critter Safari");
            if (!ui.searching()) ui.note("You get in with a ticket from Miria's contests. Every catch gives the whole group the shard. Chances for each capsule: common always, uncommon 75%, rare 50%, epic 25%, legendary 5%."
                    + " You can't miss forever: the 2nd, 3rd, 5th and 20th throw always work.");
            for (String biome : Critters.BIOMES) {
                ui.header(biome);
                Critters.ALL.stream().filter(x -> x.biome().equals(biome)).sorted(Comparator.comparingDouble(x -> -price(x.name()))).forEach(x -> {
                    int had = c.critters.getOrDefault(x.name(), 0);
                    double price = price(x.name());
                    ui.card(x.name() + " §8" + x.rarity().name().toLowerCase(), price > 0 ? Fmt.num(price) : "--", x.how() + ". " + (had == 0 ? "Not caught yet." : "Caught " + had + "."),
                            had > 0 ? Ui.GREEN : x.rarity().color, -1);
                });
            }
        }));
    }
}
