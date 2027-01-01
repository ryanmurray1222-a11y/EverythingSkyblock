package dev.everythingsb.features.fishing;

import dev.everythingsb.util.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.core.*;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class FishingTracker implements Module, Tracker {
    static final Config config = Config.INSTANCE;
    static Session session = new Session();
    static final Pet pet = new Pet("fishing", () -> session.activeMs);

    private static final Pattern SKILL = Pattern.compile("\\+([\\d,.]+) Fishing \\(([^)]+)\\)");
    private static final Pattern COINS = Pattern.compile("CATCH!.*?([\\d,]+) Coins");
    private static final Pattern SACK = Pattern.compile("\\+([\\d,]+) (.+?) \\(.*Sack");
    private static final Pattern NAMETAG = Pattern.compile("([\\d,.]+[kMB]?)/[\\d,.]+[kMB]?\\s*❤");
    private static final String[] STAT_KEYS = {"Sea Creature Chance", "Fishing Speed", "Treasure Chance",
            "Double Hook Chance", "Trophy Fish Chance", "Fishing Wisdom"};

    private static final List<String> lastStats = new ArrayList<>();
    private record Drop(String item, long at, int kills) {}
    private final List<Drop> pending = new ArrayList<>();
    private final List<String> stats = lastStats;

    private final Map<Integer, Long> mine = new HashMap<>();   // nametag entity id -> first seen
    private final Set<Integer> seen = new HashSet<>();
    private Map<String, Integer> inventory;
    private Object world;
    private Vec3 bobber, reelPos;
    private long reeledAt, worldJoined, warpedAt;
    private String lastSkill = "", upgrade = "";
    private int ticks;
    private boolean debug;
    private Set<String> wanted = Set.of();
    private String area = "Unknown", spot = "Unknown (water)";
    private double lastXpTotal = -1;
    private long lastSkillAt;
    private long lastTick = System.currentTimeMillis();

    @Override public String id() { return "fishing"; }
    @Override public String name() { return "Fishing Tracker"; }
    @Override public Collection<String> priceIds() { return wanted; }
    @Override
    public List<Page> pages() {
        return List.of(new Page("Fishing", ui -> {
            ui.header("Tracker");
            ui.toggle("Show tracker", config.visible, () -> config.visible = !config.visible);
            ui.toggle("Show fishing stats", config.showStats, () -> config.showStats = !config.showStats);
            ui.toggle("Show next upgrade", config.showUpgrade, () -> config.showUpgrade = !config.showUpgrade);
            ui.button("Bait", config.bait.replace("_BAIT", ""), () -> {
                List<String> baits = List.of("NONE", "MINNOW_BAIT", "FISH_BAIT", "LIGHT_BAIT", "DARK_BAIT", "SPIKED_BAIT",
                        "SPOOKY_BAIT", "CARROT_BAIT", "BLESSED_BAIT", "WHALE_BAIT", "ICE_BAIT", "SHARK_BAIT", "CORRUPTED_BAIT");
                config.bait = baits.get((baits.indexOf(config.bait) + 1) % baits.size());
            });
            ui.button("Reset kills since RNG", String.valueOf(config.killsSinceRng), () -> config.killsSinceRng = 0);
            ui.button("Start a new session", "RESET", this::reset);
            ui.header("Best spots");
            History.ranking().forEach(ui::note);
            ui.header("Past sessions");
            pastLines().forEach(ui::note);
            ui.button("Restore removed items", ">",
                    () -> config.hidden.removeIf(key -> key.startsWith("fishing:")));
        }));
    }
    @Override public void shutdown() { session.save(); History.save(); }

    @Override public String trackerTitle() { return name(); }
    @Override public String headerText() { return Fmt.time(session.activeMs); }
    @Override public void warped() { warpedAt = System.currentTimeMillis(); }
    @Override public Config.HudPos hudPos() { return config.fishingHud; }
    @Override public boolean showing() {
        return config.visible && !config.disabled.contains(id())
                && System.currentTimeMillis() - session.lastActivity < 60_000 && session.lastActivity > warpedAt;
    }
    @Override public boolean recent() { return System.currentTimeMillis() - session.lastActivity < 300_000 && session.lastActivity > warpedAt || session.paused; }
    @Override public boolean paused() { return session.paused; }
    @Override public void togglePause() { session.paused = !session.paused; }
    @Override public void resetTracker() { reset(); }

    @Override
    public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {
        node.executes(c -> { Menu.open("Fishing"); return 1; })
            .then(ClientCommands.literal("gear").executes(c -> { config.upgradeSkill = "Fishing"; Menu.open("Upgrades"); return 1; }))
            .then(ClientCommands.literal("debug").executes(c -> { debug = !debug; return 1; }))
            .then(ClientCommands.literal("anypet").executes(c -> { pet.clearTarget(); config.save(); return 1; }))
            .then(ClientCommands.literal("reset").executes(c -> { reset(); return 1; }))
            .then(ClientCommands.literal("pause").executes(c -> { session.paused = !session.paused; return 1; }));
    }

    @Override
    public void init() {
        History.load();
        session = Session.load();
        pet.resetRate();
        pet.registerPicker(Keys.PET_FISHING);
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (screen instanceof AbstractContainerScreen<?> container) {
                ScreenEvents.afterTick(screen).register(sc -> {
                    var slots = container.getMenu().slots;
                    // the last 36 slots are your own inventory
                    Gear.scan(strip(sc.getTitle().getString()),
                            slots.stream().limit(Math.max(0, slots.size() - 36)).map(slot -> slot.getItem()).toList());
                });
            }
        });
    }

    @Override
    public void tick(Minecraft mc) {
        long now = System.currentTimeMillis();
        long elapsed = now - lastTick;
        lastTick = now;
        if (mc.player == null || mc.level == null) return;

        if (world != mc.level) {
            world = mc.level; worldJoined = now; inventory = null; bobber = null; reelPos = null;
            mine.clear(); seen.clear();
        }
        // remember where each reel happened, even if you recast straight away
        if (mc.player.fishing != null) {
            if (bobber == null && !session.paused && !config.bait.equals("NONE")) {
                double used = config.baitUsePercent / 100;
                session.baitUsed.merge(config.bait, used, Double::sum);
                History.spot = area + (mc.player.fishing.isInLava() ? " (lava)" : " (water)");
                History.bait(config.bait, used);
            }
            bobber = mc.player.fishing.position();
            spot = area + (mc.player.fishing.isInLava() ? " (lava)" : " (water)");
            session.activity();
        } else if (bobber != null) {
            reelPos = bobber;
            reeledAt = now;
            bobber = null;
        }
        History.spot = spot;
        if (session.active()) {
            session.activeMs += Math.min(elapsed, 1000);
            History.time(Math.min(elapsed, 1000));
        }
        if (ticks % 1200 == 600) { History.save(); session.save(); }

        trackKills(mc, now);
        trackInventory(mc, now);
        checkDrops();
        Set<String> ids = new LinkedHashSet<>();
        pending.forEach(d -> ids.add(Items.idFor(d.item)));
        if (!config.bait.equals("NONE")) ids.add(config.bait);
        ids.addAll(session.drops.keySet());
        ids.addAll(History.ids());
        wanted = ids;
        if (++ticks % 20 == 0) {
            readTab(mc);
            upgrade = Upgrades.next(mc.player);
        }
    }

    /** A kill = a sea creature nametag that appeared where your bobber was, then hit 0 HP or vanished nearby. */
    private void trackKills(Minecraft mc, long now) {
        Set<Integer> present = new HashSet<>();
        List<Integer> dead = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof ArmorStand) || e.getCustomName() == null) continue;
            Matcher m = NAMETAG.matcher(strip(e.getCustomName().getString()));
            if (!m.find()) continue;
            int id = e.getId();
            present.add(id);
            boolean fresh = seen.add(id);
            if (fresh && reelPos != null && now - reeledAt < 4000
                    && (e.position().distanceTo(reelPos) < 8 || e.distanceTo(mc.player) < 8)) {
                mine.put(id, now);
                if (!session.paused) countRare(strip(e.getCustomName().getString()));
                if (debug) say(mc, "Tracking: " + strip(e.getCustomName().getString()));
            }
            if (mine.containsKey(id) && m.group(1).equals("0")) dead.add(id);
        }
        for (var entry : mine.entrySet()) {
            // vanished without showing 0 HP (ignore old ones, which have probably despawned)
            if (!present.contains(entry.getKey()) && now - entry.getValue() < 360_000) dead.add(entry.getKey());
        }
        for (Integer id : dead) {
            if (mine.remove(id) == null || session.paused) continue;
            session.kills++;
            config.killsSinceRng++;
            session.activity();
            config.save();
        }
        mine.keySet().retainAll(present);
    }

    /** Counts item gains, only with no menu open and shortly after fishing. */
    private void trackInventory(Minecraft mc, long now) {
        Map<String, Integer> current = new HashMap<>();
        for (ItemStack stack : mc.player.getInventory().getNonEquipmentItems()) {
            if (stack.isEmpty()) continue;
            var data = stack.get(DataComponents.CUSTOM_DATA);
            String id = data == null ? "" : data.copyTag().getStringOr("id", "");
            if (id.isEmpty()) id = Items.idFor(strip(stack.getHoverName().getString()));
            if (id.equals("SKYBLOCK_MENU") || id.endsWith("_ROD")) continue;
            current.merge(id, stack.getCount(), Integer::sum);
        }
        boolean counting = inventory != null && mc.gui.screen() == null && now - worldJoined > 5000
                && now - session.lastActivity < 60_000;
        if (counting) {
            current.forEach((id, n) -> {
                int gain = n - inventory.getOrDefault(id, 0);
                if (gain > 0) session.add(id, gain);
            });
        }
        inventory = current;
    }

    @Override
    public void chat(Component message, boolean overlay) {
        String text = strip(message.getString());
        if (overlay) {
            Matcher m = SKILL.matcher(text);
            if (m.find()) skillXp(m);
            return;
        }
        // only drops while you fish, not from slayers or dungeons, and not lines like "+3 Zombie Lord Magic Find"
        if (System.currentTimeMillis() - session.lastActivity < 60_000 && text.contains("DROP!") && text.matches(config.magicRegex)) {
            String item = text.replaceAll("^.*?DROP!", "").replaceAll("\\(\\+.*$", "").trim();
            item = item.replaceAll("^\\((.*)\\)$", "$1").replaceAll("^\\d+x ", "").trim();
            pending.add(new Drop(item, System.currentTimeMillis(), session.kills));
        }
        Matcher coins = COINS.matcher(text);
        if (coins.find() && !session.paused) session.coins += Pet.number(coins.group(1));
        if (text.startsWith("[Sacks]") && System.currentTimeMillis() - session.lastActivity < 60_000) {
            Set<String> hovers = new LinkedHashSet<>();
            collectHovers(message, hovers);
            for (String hover : hovers) {
                Matcher s = SACK.matcher(hover);
                while (s.find()) session.add(Items.idFor(s.group(2)), (long) Pet.number(s.group(1)));
            }
        }
    }

    private void reset() {
        if (session.activeMs > 60_000) {
            double profit = session.value(config.priceMode) - Session.baitCost(session.baitUsed);
            config.pastSessions.add(0, String.format("%s: %d min, %d kills, %s XP, %s profit",
                    java.time.LocalDate.now(), session.activeMs / 60_000, session.kills,
                    fmt(session.skillXp), fmt(profit)));
            while (config.pastSessions.size() > 12) config.pastSessions.remove(config.pastSessions.size() - 1);
            config.save();
        }
        session = new Session();
        session.save();
        pet.resetRate();
    }

    /** Rod, armor and enchant suggestions, shown on the Upgrades tab. */
    public static void gearCards(Ui ui) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        ui.header("Your next fishing upgrades");
        double speed = 0;
        for (String line : lastStats) {
            Matcher m = Pattern.compile("Fishing Speed.*?([\\d,.]+)\\s*$").matcher(line);
            if (m.find()) speed = Pet.number(m.group(1));
        }
        for (String line : Gear.report(player, speed)) {
            int colon = line.indexOf(':');
            if (line.startsWith("  ") || colon < 0) { ui.note(line.trim()); continue; }
            String body = line.substring(colon + 1).trim();
            boolean upgrade = body.contains("->");
            ui.card(line.substring(0, colon), upgrade ? "UPGRADE" : "", body.replace("->", ">>"),
                    upgrade ? Ui.GOLD : Ui.PURPLE, -1);
        }
    }

    public static List<Rates.Spot> spots() { return History.spots(); }

    static List<String> pastLines() {
        return config.pastSessions.isEmpty() ? List.of("A session is stored here when you use /fp reset.") : config.pastSessions;
    }

    private void countRare(String nametag) {
        for (String name : config.rareCreatures) {
            if (!nametag.contains(name)) continue;
            Config.Rare r = config.rares.computeIfAbsent(name, k -> new Config.Rare());
            r.count++;
            r.lastAt = System.currentTimeMillis();
            r.killsAt = session.kills;
            config.save();
            return;
        }
    }

    /** Resets "since RNG" once a magic find drop is confirmed to be worth enough. */
    private void checkDrops() {
        // a copy, because anything said in chat comes straight back to chat() and could add to the list
        for (Drop d : List.copyOf(pending)) {
            Double set = config.rngValues.get(d.item);
            double value = set != null ? set : Prices.get(Items.idFor(d.item), Config.PriceMode.INSTA_SELL);
            if (value < 0 && System.currentTimeMillis() - d.at < 60_000) continue; // still loading
            pending.remove(d);
            if (value >= config.rngMinimum) {
                config.killsSinceRng = Math.max(0, session.kills - d.kills);
                config.lastRng = d.item + " (" + fmt(value) + ")";
                config.save();
            } else if (value < 0) {
                say(Minecraft.getInstance(), "No price for " + d.item + ". Add it to rngValues in fishprofit.json if it is worth 1M+.");
            }
        }
    }

    /** Uses the change in your XP total when the action bar shows it, so repeats and missed bars don't matter. */
    private void skillXp(Matcher m) {
        long now = System.currentTimeMillis();
        double gain = Pet.number(m.group(1));
        String progress = m.group(2);
        boolean changed = !m.group().equals(lastSkill) || now - lastSkillAt > 3000;
        lastSkill = m.group();
        lastSkillAt = now;
        double add = changed ? gain : 0;
        if (progress.matches("[\\d,.]+/.*")) {
            double total = Pet.number(progress.substring(0, progress.indexOf('/')));
            if (lastXpTotal >= 0 && total >= lastXpTotal && total - lastXpTotal < gain * 20) add = total - lastXpTotal;
            lastXpTotal = total;
        }
        if (add > 0) {
            if (!session.paused) session.skillXp += add;
            session.activity();
        }
    }

    private static void say(Minecraft mc, String text) {
        mc.player.sendSystemMessage(Component.literal("[FP] " + text));
    }

    private static void collectHovers(Component c, Set<String> out) {
        if (c.getStyle().getHoverEvent() instanceof HoverEvent.ShowText show) out.add(strip(show.value().getString()));
        for (Component child : c.getSiblings()) collectHovers(child, out);
    }

    private void readTab(Minecraft mc) {
        if (mc.getConnection() == null) return;
        List<PlayerInfo> players = new ArrayList<>(mc.getConnection().getListedOnlinePlayers());
        players.sort(Comparator.comparing((PlayerInfo p) -> p.getTeam() == null ? "" : p.getTeam().getName())
                .thenComparing(p -> p.getProfile().name()));
        stats.clear();
        boolean inPet = false;
        for (PlayerInfo p : players) {
            if (p.getTabListDisplayName() == null) continue;
            String line = strip(p.getTabListDisplayName().getString()).trim();
            if (line.startsWith("Pet:")) inPet = true;
            else if (line.isEmpty()) inPet = false;
            if (inPet) { pet.line(line); pet.progress(line); }
            if (line.startsWith("Area:")) area = line.substring(5).trim();
            for (String key : STAT_KEYS) if (line.startsWith(key)) stats.add(line);
        }
    }

    @Override
    public List<Row> rows() {
        var mode = config.priceMode;
        double bait = Session.baitCost(session.baitUsed), profit = session.value(mode) - bait;
        List<Row> rows = new ArrayList<>();
        rows.add(Row.section("SESSION", "TOTAL", "PER HOUR"));
        rows.add(Row.stat("Kills", fmt(session.kills), fmt(session.perHour(session.kills)), Ui.WHITE));
        rows.add(Row.stat("Fishing XP", fmt(session.skillXp), fmt(session.perHour(session.skillXp)), Ui.ACCENT));
        if (session.coins > 0) rows.add(Row.stat("Coins caught", fmt(session.coins), fmt(session.perHour(session.coins)), Ui.GOLD));
        if (bait > 0) rows.add(Row.stat("Bait cost", "-" + fmt(bait), "-" + fmt(session.perHour(bait)), Ui.RED));
        rows.add(Row.stat("Profit", fmt(profit), fmt(session.perHour(profit)), Ui.GOLD));
        rows.add(Row.value("Kills since RNG", String.valueOf(config.killsSinceRng), Ui.PURPLE));
        rows.add(Row.value("Last RNG", config.lastRng, Ui.PURPLE));
        rows.add(Row.value((pet.name == null ? "Pet" : pet.name) + " to 100", pet.eta(), Ui.GREEN));
        Ranks.add(rows, "Fishing");
        if (!config.rares.isEmpty()) {
            rows.add(Row.line());
            rows.add(Row.section("RARE CREATURES", "COUNT", "LAST"));
            config.rares.entrySet().stream()
                    .sorted((a, b) -> Long.compare(b.getValue().lastAt, a.getValue().lastAt)).limit(5)
                    .forEach(e -> rows.add(Row.stat(e.getKey(), String.valueOf(e.getValue().count),
                            (System.currentTimeMillis() - e.getValue().lastAt) / 60_000 + "m ago", Ui.BLUE)));
        }
        if (!session.drops.isEmpty()) {
            rows.add(Row.line());
            rows.add(Row.section("DROPS", "COUNT", "VALUE"));
            session.drops.entrySet().stream()
                    .sorted((a, b) -> Double.compare(worth(b.getKey(), b.getValue()), worth(a.getKey(), a.getValue())))
                    .limit(MAX_ITEMS).forEach(e -> {
                        String id = e.getKey();
                        rows.add(Row.stat(Fmt.title(id), fmt(e.getValue()), fmt(worth(id, e.getValue())), Ui.GOLD).onClick(() -> {
                            session.drops.remove(id);
                            config.hidden.add("fishing:" + id);
                            config.save();
                            session.save();
                        }));
                    });
            if (session.drops.size() > MAX_ITEMS) rows.add(Row.tip((session.drops.size() - MAX_ITEMS) + " more counted in the profit"));
        }
        long missing = session.unpriced(mode);
        if (config.showStats || config.showUpgrade || missing > 0) rows.add(Row.line());
        if (config.showStats) {
            rows.add(Row.section("STATS", null, null));
            if (stats.isEmpty()) rows.add(Row.tip("Enable the Stats tab widget"));
            for (String line : stats) {
                int colon = line.indexOf(':');
                rows.add(colon < 0 ? new Row(line) : Row.value(line.substring(0, colon), line.substring(colon + 1).trim(), Ui.WHITE));
            }
        }
        if (config.showUpgrade) rows.add(Row.tip("Next upgrade: " + upgrade));
        if (missing > 0) rows.add(Row.tip(missing + " items without a price yet"));
        return rows;
    }

    private static double worth(String id, long n) { return Math.max(0, Prices.get(id, config.priceMode)) * n; }

    private static String fmt(double v) {
        if (v >= 1e9) return String.format("%.2fB", v / 1e9);
        if (v >= 1e6) return String.format("%.2fM", v / 1e6);
        if (v >= 1e3) return String.format("%.1fk", v / 1e3);
        return String.format("%.0f", v);
    }

    private static String strip(String s) { return s.replaceAll("§.", ""); }
}
