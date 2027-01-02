package dev.everythingsb.features.fishing;

import dev.everythingsb.util.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.core.*;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class FishingTracker implements Module, Tracker {
    static final Config config = Config.INSTANCE;
    static Session session = new Session();
    static final Pet pet = new Pet("fishing", () -> session.activeMs);

    private static final SkillXp xp = new SkillXp("Fishing");
    private static final Stash.Share stash = new Stash.Share();
    private static final Pattern COINS = Pattern.compile("CATCH!.*?([\\d,]+) Coins");
    private static final Pattern SACK = Pattern.compile("\\+([\\d,]+) (.+?) \\(.*Sack"), SACK_OUT = Pattern.compile("-([\\d,]+) (.+?) \\(.*Sack");

    /** Moving things in or out of a sack by hand isn't fishing. */
    private static boolean fromMenu() {
        return System.currentTimeMillis() - Containers.lastOpen < 35_000 && Containers.lastTitle.matches("(?i).*(bazaar|auction|sack|stash|trade|order|backpack|chest|storage).*");
    }
    private static final String[] STAT_KEYS = {"Sea Creature Chance", "Fishing Speed", "Treasure Chance",
            "Double Hook Chance", "Trophy Fish Chance", "Fishing Wisdom"};

    private static final List<String> lastStats = new ArrayList<>();
    private record Drop(String item, long at, int kills) {}
    private final List<Drop> pending = new ArrayList<>();
    private final List<String> stats = lastStats;

    private Map<String, Integer> inventory;
    private Object world;
    private Vec3 bobber;
    private long worldJoined, warpedAt, pausedAt, castAt;
    private String upgrade = "";
    private int ticks;
    private Set<String> wanted = Set.of();
    private String area = "Unknown", spot = "Unknown (water)";
    private long lastTick = System.currentTimeMillis();

    @Override public String id() { return "fishing"; }
    @Override public String name() { return "Fishing Tracker"; }
    @Override public Collection<String> priceIds() { return wanted; }
    @Override
    public List<Page> pages() {
        return List.of(new Page("Fishing", ui -> {
            ui.header("Tracker");
            ui.toggle("Show tracker", config.visible, () -> config.visible = !config.visible);
            ui.toggle("Double hooks in drop style", config.doubleHooks, () -> config.doubleHooks = !config.doubleHooks);
            ui.toggle("Show fishing stats", config.showStats, () -> config.showStats = !config.showStats);
            ui.toggle("Show next upgrade", config.showUpgrade, () -> config.showUpgrade = !config.showUpgrade);
            ui.button("Bait", config.bait.replace("_BAIT", ""), () -> {
                List<String> baits = List.of("NONE", "MINNOW_BAIT", "FISH_BAIT", "LIGHT_BAIT", "DARK_BAIT", "SPIKED_BAIT",
                        "SPOOKY_BAIT", "CARROT_BAIT", "BLESSED_BAIT", "WHALE_BAIT", "ICE_BAIT", "SHARK_BAIT", "CORRUPTED_BAIT");
                config.bait = baits.get((baits.indexOf(config.bait) + 1) % baits.size());
            });
            ui.button("Reset creatures since RNG", String.valueOf(config.killsSinceRng), () -> config.killsSinceRng = 0);
            ui.button("Start a new session", "RESET", this::reset);
            ui.header("Best spots");
            History.ranking().forEach(ui::note);
            ui.header("Past sessions");
            pastLines().forEach(ui::note);
            ui.button("Restore removed items", ">",
                    () -> config.hidden.removeIf(key -> key.startsWith("fishing:")));
        }));
    }
    @Override public void shutdown() { History.save(); }

    @Override public String trackerTitle() { return name(); }
    @Override public String headerText() { return Fmt.time(session.activeMs); }
    @Override public void warped() { warpedAt = System.currentTimeMillis(); }
    @Override public Config.HudPos hudPos() { return config.fishingHud; }
    @Override public boolean showing() {
        return config.visible && !config.disabled.contains(id())
                && System.currentTimeMillis() - session.lastActivity < 60_000 && session.lastActivity > warpedAt;
    }
    @Override public boolean recent() { return System.currentTimeMillis() - session.lastActivity < 300_000 && session.lastActivity > warpedAt || session.paused; }
    @Override public long workedAt() { return session.lastActivity; }
    @Override public boolean paused() { return session.paused; }
    @Override public void togglePause() { session.paused = !session.paused; pausedAt = System.currentTimeMillis(); }
    @Override public void resetTracker() { reset(); }
    @Override public void newLobby() { reset(); }

    @Override
    public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {
        node.executes(c -> { Menu.open("Fishing"); return 1; })
            .then(ClientCommands.literal("anypet").executes(c -> { pet.clearTarget(); config.save(); return 1; }))
            .then(ClientCommands.literal("reset").executes(c -> { reset(); return 1; }))
            .then(ClientCommands.literal("pause").executes(c -> { togglePause(); return 1; }));
    }

    @Override
    public void init() {
        History.load();
        pet.resetRate();
        pet.registerPicker(Keys.PET_FISHING);
    }

    @Override
    public void tick(Minecraft mc) {
        long now = System.currentTimeMillis();
        long elapsed = now - lastTick;
        lastTick = now;
        if (mc.player == null || mc.level == null) return;

        if (world != mc.level) {
            world = mc.level; worldJoined = now; inventory = null; bobber = null;
        }
        // remember where each reel happened, even if you recast straight away
        if (mc.player.fishing != null) {
            if (bobber == null) { resume(); castAt = now; }
            if (bobber == null && !session.paused) {
                History.spot = area + (mc.player.fishing.isInLava() ? " (lava)" : " (water)");
                BaitModule.cast();
            }
            bobber = mc.player.fishing.position();
            spot = area + (mc.player.fishing.isInLava() ? " (lava)" : " (water)");
            session.activity();
        } else {
            if (bobber != null) reeledAt = now;
            bobber = null;
        }
        // a double hook without a creature line we know
        if (waiting && now - doubleAt > 2500) { waiting = false; count("Sea Creature", 2); announce("Sea Creature"); }
        stash.tick(session.active());
        History.spot = spot;
        if (session.active()) {
            session.activeMs += Math.min(elapsed, 1000);
            History.time(Math.min(elapsed, 1000));
        }
        if (ticks % 1200 == 600) History.save();

        trackInventory(mc, now);
        checkDrops();
        checkExpected(now);
        Set<String> ids = new LinkedHashSet<>();
        pending.forEach(d -> ids.add(Market.idFor(d.item)));
        if (!config.bait.equals("NONE")) ids.add(config.bait);
        ids.addAll(session.baitUsed.keySet());
        ids.addAll(session.drops.keySet());
        ids.addAll(History.ids());
        wanted = ids;
        if (++ticks % 20 == 0) {
            readTab(mc);
            if (config.showUpgrade && session.active()) upgrade = dev.skyupgrade.client.UpgradeModule.next(upgradeTab());
        }
    }

    /** Counts item gains, only with no menu open and shortly after fishing. */
    private void trackInventory(Minecraft mc, long now) {
        Map<String, Integer> current = new HashMap<>();
        for (ItemStack stack : mc.player.getInventory().getNonEquipmentItems()) {
            if (stack.isEmpty()) continue;
            String id = Stacks.tracked(stack);
            if (id.isEmpty()) id = Market.idFor(strip(stack.getHoverName().getString()));
            // bait goes in and out of your bag and sack, it isn't a catch
            if (id.equals("SKYBLOCK_MENU") || id.endsWith("_ROD") || id.endsWith("_BAIT")) continue;
            current.merge(id, stack.getCount(), Integer::sum);
        }
        boolean counting = inventory != null && mc.gui.screen() == null && now - worldJoined > 5000 && fishing();
        if (counting) {
            inventory.forEach((id, n) -> gone.add(id, n - current.getOrDefault(id, 0)));
            Map<String, Long> gained = new HashMap<>();
            current.forEach((id, n) -> {
                long gain = n - inventory.getOrDefault(id, 0);
                if (gain > 0) gained.put(id, gain);
            });
            gained.forEach(this::gain);
        }
        inventory = current;
    }

    /** Sacks report up to half a minute late, and finishing off a creature can take a while. */
    private boolean fishing() {
        long now = System.currentTimeMillis();
        return now - session.lastActivity < 60_000 || now - creatureAt < 150_000 && session.lastActivity > warpedAt;
    }

    /** What left your inventory or sacks lately. Sack messages come every 30 seconds. */
    private final Compacting.Gone gone = new Compacting.Gone(40_000);
    /** Chat already said you got these. Counted by themselves if they don't turn up in your inventory or sacks. */
    private final Map<String, long[]> expected = new HashMap<>();
    private final Map<String, Long> arrived = new HashMap<>();

    /**
     * Counts new items once. The same item that just left is only moving, for example from your inventory into a sack.
     * One made by compacting replaces what it was made from, all the way down: blocks from enchanted items from raw ones.
     */
    private void gain(String id, long n) {
        arrived.put(id, System.currentTimeMillis());
        expected.computeIfPresent(id, (k, e) -> e[0] > n ? new long[] {e[0] - n, e[1]} : null);
        long fresh = n - gone.take(id, n);
        if (fresh <= 0) return;
        session.add(id, fresh);
        Compacting.Part part = Compacting.from(id);
        if (part != null) session.remove(part.id(), gone.take(part.id(), fresh * part.count()));
    }

    /** A drop that chat announced but that never showed up by itself, such as one in a sack without a message. */
    private void checkExpected(long now) {
        if (expected.isEmpty()) return;
        expected.entrySet().removeIf(e -> {
            if (now - e.getValue()[1] < 45_000) return false;
            session.add(e.getKey(), e.getValue()[0]);
            return true;
        });
    }

    private static final Pattern ANNOUNCED = Pattern.compile("^\\W*(?:[A-Z]+ ){1,4}DROP! (.+)$");

    private void announced(String text) {
        Matcher m = ANNOUNCED.matcher(text);
        if (!m.find() || text.contains("Shard")) return;
        String item = m.group(1).replaceAll("\\([^()]*(Magic Find|Pet Luck)[^()]*\\).*$", "").trim().replaceAll("^\\((.*)\\)$", "$1").replaceAll("[!.]+$", "").trim();
        long n = 1;
        Matcher count = Pattern.compile("^(\\d+)x (.+)$").matcher(item);
        if (count.find()) { n = Long.parseLong(count.group(1)); item = count.group(2); }
        String id = Market.idFor(item);
        if (id.endsWith("_BAIT") || System.currentTimeMillis() - arrived.getOrDefault(id, 0L) < 3000) return;
        long add = n;
        expected.merge(id, new long[] {n, System.currentTimeMillis()}, (a, b) -> new long[] {a[0] + add, b[1]});
    }

    /** From BaitModule: bait used, or given back when it turns out none was. */
    static void bait(String id, double n) { if (!session.paused) session.bait(id, n); }

    @Override
    public void chat(Component message, boolean overlay) {
        String text = strip(message.getString());
        if (overlay) {
            if (xp.bar(text, session.paused)) session.activity();
            return;
        }
        creature(message, Stacks.clean(message.getString()));
        if (fishing()) { announced(text); }
        if (fishing()) Shards.read(text).forEach((id, n) -> session.add(id, n));
        // only drops while you fish, not from slayers or dungeons, and not lines like "+3 Zombie Lord Magic Find"
        if (System.currentTimeMillis() - session.lastActivity < 60_000 && text.contains("DROP!") && text.matches(config.magicRegex)) {
            String item = text.replaceAll("^.*?DROP!", "").replaceAll("\\(\\+.*$", "").trim();
            item = item.replaceAll("^\\((.*)\\)$", "$1").replaceAll("^\\d+x ", "").trim();
            pending.add(new Drop(item, System.currentTimeMillis(), session.kills));
        }
        Matcher coins = COINS.matcher(text);
        if (coins.find() && !session.paused) session.coins += Pet.number(coins.group(1));
        if (text.startsWith("[Sacks]") && fishing() && !fromMenu()) {
            Set<String> hovers = new LinkedHashSet<>();
            collectHovers(message, hovers);
            Map<String, Long> in = new LinkedHashMap<>();
            for (String hover : hovers) {
                for (Matcher s = SACK.matcher(hover); s.find(); ) in.merge(Market.idFor(s.group(2)), (long) Pet.number(s.group(1)), Long::sum);
                for (Matcher s = SACK_OUT.matcher(hover); s.find(); ) gone.add(Market.idFor(s.group(2)), (long) Pet.number(s.group(1)));
            }
            in.forEach((id, n) -> { if (!id.endsWith("_BAIT")) gain(id, n); });
        }
    }

    /** The upgrades tab for where you fish. */
    private String upgradeTab() {
        boolean lava = spot.endsWith("(lava)");
        if (area.contains("Crystal Hollows")) return "worms";
        if (area.contains("Bayou")) return "bayou";
        if (area.contains("Jerry")) return "jerry";
        return lava ? "lava" : "water";
    }

    private static double price(String id) { return Prices.get(id, config.priceMode); }

    private static double profit() {
        return session.value(config.priceMode) + stash.value(session.drops, FishingTracker::price) - Session.baitCost(session.baitUsed);
    }

    private void reset() {
        if (session.activeMs > 60_000) {
            double profit = profit();
            config.pastSessions.add(0, String.format("%s: %d min, %d sea creatures, %s XP, %s profit",
                    java.time.LocalDate.now(), session.activeMs / 60_000, session.kills,
                    fmt(xp.gained()), fmt(profit)));
            while (config.pastSessions.size() > 12) config.pastSessions.remove(config.pastSessions.size() - 1);
            config.save();
        }
        session = new Session();
        gone.clear();
        expected.clear();
        BaitModule.reset();
        xp.reset();
        stash.reset();
        pet.resetRate();
    }

    public static List<Rates.Spot> spots() { return History.spots(); }

    static List<String> pastLines() {
        return config.pastSessions.isEmpty() ? List.of("A session of at least a minute is listed here once it ends.") : config.pastSessions;
    }

    /** Chat line -> creature, from sea_creatures.txt. */
    private static final Map<String, String> CREATURES = new HashMap<>();
    static {
        try (var in = new java.io.BufferedReader(new java.io.InputStreamReader(Objects.requireNonNull(
                FishingTracker.class.getResourceAsStream("/sea_creatures.txt")), java.nio.charset.StandardCharsets.UTF_8))) {
            in.lines().filter(l -> l.contains("|")).forEach(l -> CREATURES.put(l.substring(l.indexOf('|') + 1), l.substring(0, l.indexOf('|'))));
        } catch (Exception e) { System.err.println("[everythingsb] sea_creatures.txt: " + e); }
    }
    private static final Pattern DOUBLE = Pattern.compile("(?i)\\b(?:it's a )?double hook\\b!?(?: woot woot!)?(?! chance)");
    private long doubleAt, creatureAt, reeledAt;
    private boolean waiting, lastDouble, hide;
    private String lastCreature = "";

    /** Every sea creature has its own chat line when you hook it, with another line for a double hook. */
    private void creature(Component message, String text) {
        hide = false;
        long now = System.currentTimeMillis();
        boolean twice = DOUBLE.matcher(text).find() && !text.matches("^[^\\n]{0,40}\\w: .*");
        String rest = twice ? DOUBLE.matcher(text).replaceAll("").replaceAll("^\\W+", "").trim() : text, name = CREATURES.get(rest);
        if (name == null && !twice && unknown(message, text, now)) {
            name = "Sea Creature";
            Containers.note("new sea creature? " + text);
        }
        if (name == null) {
            if (!twice) return;
            hide = true;
            // normally the double hook line comes first. If it came right behind the creature, it belongs to that one
            if (now - creatureAt < 400 && !lastDouble) { lastDouble = true; count(lastCreature, 1); announce(lastCreature); }
            else { waiting = true; doubleAt = now; }
            return;
        }
        session.activity();
        resume();
        lastDouble = twice || waiting && now - doubleAt < 2500;
        waiting = false;
        creatureAt = now;
        lastCreature = name;
        count(name, lastDouble ? 2 : 1);
        if (lastDouble) { hide = true; announce(name); }
    }

    private void count(String name, int n) {
        if (session.paused) return;
        session.kills += n;
        config.killsSinceRng += n;
        if (config.rareCreatures.contains(name)) {
            Config.Rare r = session.rares.computeIfAbsent(name, k -> new Config.Rare());
            r.count += n;
            r.lastAt = System.currentTimeMillis();
        }
        config.save();
    }

    private static void announce(String name) {
        if (config.doubleHooks) Minecraft.getInstance().player.sendSystemMessage(Component.literal("§3[SE] §b§lDOUBLE HOOK! §f2x " + name));
    }

    @Override public boolean hides(Component message) { return hide && config.doubleHooks; }

    /** Catch messages are one plain green sentence right after you reel in. For creatures that aren't in the list yet. */
    private boolean unknown(Component message, String text, long now) {
        if (bobber == null ? now - reeledAt > 1500 : now - castAt > 1000) return false;
        if (text.length() < 12 || !text.matches("[A-Z][^:\\[\\d+]+[.!?]") || text.matches("(?i).*(available|abilit|unlock|equip|shard|coins|inventory|stash|sack|warp|profile|cooldown|mana|purchase|sold|bought|claimed|catch).*")) return false;
        String raw = message.getString();
        if (raw.contains("§")) return raw.matches("(?:§r)*§a[^§]+(?:§r)?");
        List<Integer> colors = new ArrayList<>();
        colors(message, null, colors);
        return !colors.isEmpty() && colors.stream().allMatch(c -> c != null && c == 0x55FF55);
    }

    private static void colors(Component c, Integer above, List<Integer> out) {
        var own = c.getStyle().getColor();
        Integer color = own != null ? Integer.valueOf(own.getValue()) : above;
        StringBuilder children = new StringBuilder();
        for (Component child : c.getSiblings()) { children.append(child.getString()); colors(child, color, out); }
        if (!c.getString().equals(children.toString())) out.add(color);
    }

    /** Fishing again ends a pause. */
    private void resume() { if (session.paused && System.currentTimeMillis() - pausedAt > 3000) session.paused = false; }

    /** "Sea Creature Chance: α32.5%" -> "α32.5%". */
    private static String small(String line) {
        String value = line.substring(line.indexOf(':') + 1).trim();
        if (!value.isEmpty() && !Character.isDigit(value.charAt(0)) && value.charAt(0) != '+') return value;
        String[] icons = {"α", "☂", "⛃", "⚓", "♔", "☯"};
        for (int i = 0; i < STAT_KEYS.length; i++) if (line.startsWith(STAT_KEYS[i])) return icons[i] + value;
        return value;
    }

    /** Resets "since RNG" once a magic find drop is confirmed to be worth enough. */
    private void checkDrops() {
        // a copy, because anything said in chat comes straight back to chat() and could add to the list
        for (Drop d : List.copyOf(pending)) {
            Double set = config.rngValues.get(d.item);
            double value = set != null ? set : Prices.get(Market.idFor(d.item), Config.PriceMode.INSTA_SELL);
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
        xp.tab(Place.tab, session.paused || !session.active());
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
        double bait = Session.baitCost(session.baitUsed), profit = profit();
        List<Row> rows = new ArrayList<>();
        rows.add(Row.section("SESSION", "TOTAL", "PER HOUR"));
        rows.add(Row.stat("Sea creatures", fmt(session.kills), fmt(session.perHour(session.kills)), Ui.WHITE));
        rows.add(Row.stat("Fishing XP", fmt(xp.gained()), fmt(session.perHour(xp.gained())), Ui.ACCENT));
        if (bait > 0) rows.add(Row.stat("Bait cost", "-" + fmt(bait), "-" + fmt(session.perHour(bait)), Ui.RED));
        rows.add(Row.stat("Profit", fmt(profit), fmt(session.perHour(profit)), Ui.GOLD));
        rows.add(Row.value("Since RNG: §f" + config.killsSinceRng, "Last: " + config.lastRng, Ui.PURPLE));
        pet.row(rows);
        xp.rows(rows, session.activeMs);
        if (stash.gained() > 0) rows.add(Row.stat("In your stash, about", fmt(stash.gained()), fmt(stash.value(session.drops, FishingTracker::price)), Ui.GOLD));
        Ranks.add(rows, "Fishing");
        if (!session.rares.isEmpty()) {
            rows.add(Row.line());
            rows.add(Row.section("RARE CREATURES", "COUNT", "LAST"));
            session.rares.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue().lastAt, a.getValue().lastAt)).limit(5)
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
                        }));
                    });
            if (session.drops.size() > MAX_ITEMS) rows.add(Row.tip((session.drops.size() - MAX_ITEMS) + " more counted in the profit"));
        }
        long missing = session.unpriced(mode);
        if (config.showStats || config.showUpgrade || missing > 0) rows.add(Row.line());
        if (config.showStats) {
            if (stats.isEmpty()) rows.add(Row.tip("Enable the Stats tab widget"));
            // just the icon and the number, three to a line
            for (int i = 0; i < stats.size(); i += 3) rows.add(new Row(String.join("   ", stats.subList(i, Math.min(stats.size(), i + 3)).stream().map(FishingTracker::small).toList())));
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
