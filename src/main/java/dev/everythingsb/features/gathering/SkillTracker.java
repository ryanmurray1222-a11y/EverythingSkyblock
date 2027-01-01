package dev.everythingsb.features.gathering;

import com.google.gson.Gson;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.item.ItemStack;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Shared tracker for tool-based skills. Shows while you hold the tool and for 15 seconds after. */
public abstract class SkillTracker implements Module, Tracker {
    private static class Data {
        Map<String, Long> items = new LinkedHashMap<>();
        Map<String, Double> counters = new HashMap<>();
        long activeMs;
    }

    private static final Pattern SACK = Pattern.compile("\\+([\\d,]+) (.+?) \\(.*Sack"), SACK_OUT = Pattern.compile("-([\\d,]+) (.+?) \\(.*Sack");

    private final String id, skill;
    private final Pattern tool, skillLine;
    private final Map<String, Pattern> chatCounters;
    private final List<String> tabCounters;
    private final KeyMapping petKey;
    private final Path file;
    protected final Pet pet;

    private Data data = new Data();
    private final Map<String, Double> tabTotals = new HashMap<>();
    private Map<String, Integer> inventory;
    private Object world;
    private boolean paused, debug, warped;
    private long lastTool, lastSkillAt, worldJoined, lastTick = System.currentTimeMillis();
    private String lastSkill = "";
    private double lastXpTotal = -1;
    private int ticks;
    private long pausedAt;
    /** Items that just left your inventory, to recognise compacting. */
    private record Loss(long count, long at) {}
    private final Map<String, Loss> lost = new HashMap<>();

    protected SkillTracker(String id, String skill, String toolRegex, KeyMapping petKey,
                           Map<String, Pattern> chatCounters, List<String> tabCounters) {
        this.id = id;
        this.skill = skill;
        this.tool = Pattern.compile(toolRegex);
        this.skillLine = Pattern.compile("\\+([\\d,.]+) " + skill + " \\(([^)]+)\\)");
        this.petKey = petKey;
        this.chatCounters = chatCounters;
        this.tabCounters = tabCounters;
        this.pet = new Pet(id, () -> data.activeMs);
        this.file = FabricLoader.getInstance().getConfigDir().resolve("everythingsb_" + id + ".json");
    }

    protected abstract boolean wanted(String itemId);

    /** Counters in the order they're shown. */
    protected abstract List<String> counterNames();

    /** Counters that are worth coins: name -> item ID. */
    protected Map<String, String> valued() { return Map.of(); }

    /** Extra lines under the session totals. */
    protected void extraRows(List<Row> rows) {}

    protected boolean counting() { return active() && !paused; }

    /** Subclasses can read extra tab list lines. */
    protected void tabLine(String line) {}

    @Override public String id() { return id; }
    @Override public String name() { return skill + " Tracker"; }
    @Override
    public Collection<String> priceIds() {
        Set<String> ids = new LinkedHashSet<>(data.items.keySet());
        ids.addAll(valued().values());
        return ids;
    }

    @Override
    public void init() {
        try {
            if (Files.exists(file)) data = new Gson().fromJson(Files.readString(file), Data.class);
        } catch (Exception e) {
            System.err.println("[everythingsb] bad " + id + " file: " + e);
        }
        pet.resetRate();
        pet.registerPicker(petKey);
        // the session from before places were recorded still counts once
        if (!Rates.has(id) && data.activeMs > 0) {
            var old = Rates.at(id, "Earlier session");
            old.ms = data.activeMs;
            data.items.forEach((item, n) -> old.items.put(item, (double) n));
        }
    }

    @Override
    public void shutdown() {
        try { Files.writeString(file, new Gson().toJson(data)); }
        catch (Exception e) { System.err.println("[everythingsb] " + id + " save failed: " + e); }
    }

    private boolean active() { return System.currentTimeMillis() - lastTool < 15_000; }

    private void addItem(String item, long n) {
        if (!Config.INSTANCE.hidden.contains(id + ":" + item)) data.items.merge(item, n, Long::sum);
        Rates.at(id, Place.area).items.merge(item, (double) n, Double::sum);
        warped = false;
    }

    /** Counts new items. If one was compacted from another that just left, that other one stops counting. */
    private void gain(Map<String, Long> gained, Map<String, Long> gone) {
        gained.forEach(this::addItem);
        gained.forEach((item, n) -> {
            Compacting.Part part = Compacting.from(item);
            long used = part == null ? 0 : Math.min(n * part.count(), gone.getOrDefault(part.id(), 0L));
            if (used <= 0) return;
            gone.merge(part.id(), -used, Long::sum);
            lost.remove(part.id());
            data.items.computeIfPresent(part.id(), (k, have) -> have > used ? have - used : null);
            Rates.at(id, Place.area).items.computeIfPresent(part.id(), (k, have) -> have > used ? have - used : null);
        });
    }

    private void add(String counter, double n) {
        if (valued().containsKey(counter)) Rates.at(id, Place.area).items.merge(valued().get(counter), n, Double::sum);
        data.counters.merge(counter, n, Double::sum);
        if (n > 0) warped = false;
    }

    @Override
    public void tick(Minecraft mc) {
        long now = System.currentTimeMillis(), elapsed = Math.min(now - lastTick, 1000);
        lastTick = now;
        if (world != mc.level) { world = mc.level; worldJoined = now; inventory = null; }
        if (tool.matcher(mc.player.getMainHandItem().getHoverName().getString()).find()) lastTool = now;
        if (active() && !paused) {
            data.activeMs += elapsed;
            Rates.at(id, Place.area).ms += elapsed;
        }

        Map<String, Integer> current = new HashMap<>();
        for (ItemStack stack : mc.player.getInventory().getNonEquipmentItems()) {
            if (stack.isEmpty()) continue;
            var custom = stack.get(DataComponents.CUSTOM_DATA);
            String item = custom == null ? "" : custom.copyTag().getStringOr("id", "");
            if (item.isEmpty()) item = Items.idFor(stack.getHoverName().getString());
            if (wanted(item)) current.merge(item, stack.getCount(), Integer::sum);
        }
        // the baseline keeps updating while paused, so what you picked up before resuming is never counted
        if (inventory != null && active() && mc.gui.screen() == null && now - worldJoined > 5000) {
            Map<String, Long> gained = new HashMap<>(), gone = new HashMap<>();
            current.forEach((item, n) -> {
                long gain = n - inventory.getOrDefault(item, 0);
                if (gain > 0) gained.put(item, gain);
            });
            lost.values().removeIf(l -> now - l.at() > 2000);
            inventory.forEach((item, n) -> {
                long loss = n - current.getOrDefault(item, 0);
                if (loss > 0) lost.merge(item, new Loss(loss, now), (a, b) -> new Loss(a.count() + b.count(), now));
            });
            lost.forEach((item, l) -> gone.put(item, l.count()));
            if (!gained.isEmpty()) resumeIfWorking();
            if (!paused) gain(gained, gone);
        }
        inventory = current;
        if (++ticks % 20 == 0) readTab(mc);
        if (ticks % 1200 == 0) { shutdown(); Rates.save(); }
    }

    private void readTab(Minecraft mc) {
        if (mc.getConnection() == null) return;
        List<PlayerInfo> players = new ArrayList<>(mc.getConnection().getListedOnlinePlayers());
        players.sort(Comparator.comparing((PlayerInfo p) -> p.getTeam() == null ? "" : p.getTeam().getName())
                .thenComparing(p -> p.getProfile().name()));
        boolean inPet = false;
        for (PlayerInfo p : players) {
            if (p.getTabListDisplayName() == null) continue;
            String line = strip(p.getTabListDisplayName().getString()).trim();
            if (line.startsWith("Pet:")) inPet = true;
            else if (line.isEmpty()) inPet = false;
            if (inPet) { pet.line(line); pet.progress(line); }
            tabLine(line);
            for (String name : tabCounters) {
                if (!line.startsWith(name + ": ")) continue;
                String value = line.substring(name.length() + 2).trim();
                if (!value.matches("[\\d,.]+[kKmM]?")) continue;
                double total = Pet.number(value);
                Double before = tabTotals.put(name, total);
                if (before != null && total > before && active() && !paused) add(name, total - before);
            }
        }
    }

    @Override
    public void chat(Component message, boolean overlay) {
        String text = strip(message.getString());
        if (overlay) {
            Matcher m = skillLine.matcher(text);
            if (m.find()) skillXp(m);
            return;
        }
        // player chat has a colon after the name, so ignore it
        if (paused || System.currentTimeMillis() - lastTool > 30_000 || text.matches("^[^\\n]{0,40}\\w: .*")) return;
        Set<String> parts = new LinkedHashSet<>();
        parts.add(text);
        hovers(message, parts);
        if (text.startsWith("[Sacks]")) {
            Map<String, Long> gained = new HashMap<>(), gone = new HashMap<>();
            for (String part : parts) {
                for (Matcher s = SACK.matcher(part); s.find(); ) {
                    String item = Items.idFor(s.group(2));
                    if (wanted(item)) gained.merge(item, (long) Pet.number(s.group(1)), Long::sum);
                }
                for (Matcher s = SACK_OUT.matcher(part); s.find(); )
                    gone.merge(Items.idFor(s.group(2)), (long) Pet.number(s.group(1)), Long::sum);
            }
            gain(gained, gone);
            return;
        }
        String all = String.join("\n", parts);
        if (debug) Minecraft.getInstance().player.sendSystemMessage(Component.literal("[SE] read: " + all.replace("\n", " | ")));
        chatCounters.forEach((name, pattern) -> {
            // a tab list total is used instead when there is one, to avoid counting twice
            if (tabTotals.containsKey(name)) return;
            for (Matcher m = pattern.matcher(all); m.find(); )
                add(name, Pet.number(m.group(1) != null ? m.group(1) : m.group(2)));
        });
    }

    private void skillXp(Matcher m) {
        long now = System.currentTimeMillis();
        double gain = Pet.number(m.group(1)), add = !m.group().equals(lastSkill) || now - lastSkillAt > 3000 ? gain : 0;
        lastSkill = m.group();
        lastSkillAt = now;
        String progress = m.group(2);
        if (progress.matches("[\\d,.]+/.*")) {
            double total = Pet.number(progress.substring(0, progress.indexOf('/')));
            if (lastXpTotal >= 0 && total >= lastXpTotal && total - lastXpTotal < gain * 20) add = total - lastXpTotal;
            lastXpTotal = total;
        }
        if (add > 0) resumeIfWorking();
        if (!paused) add(skill + " XP", add);
    }

    /** Working again ends a pause. The first seconds don't count, because the last gains arrive a little late. */
    private void resumeIfWorking() {
        if (paused && System.currentTimeMillis() - pausedAt > 3000) paused = false;
    }

    private static void hovers(Component c, Set<String> out) {
        if (c.getStyle().getHoverEvent() instanceof HoverEvent.ShowText show) out.add(strip(show.value().getString()));
        for (Component child : c.getSiblings()) hovers(child, out);
    }

    private static String strip(String s) { return s.replaceAll("§.", ""); }

    private double perHour(double v) { return data.activeMs < 30_000 ? 0 : v / (data.activeMs / 3_600_000.0); }

    private double price(String item) { return Math.max(0, Prices.get(item, Config.INSTANCE.priceMode)); }

    private double value() {
        double total = data.items.entrySet().stream().mapToDouble(e -> price(e.getKey()) * e.getValue()).sum();
        for (var e : valued().entrySet()) total += price(e.getValue()) * data.counters.getOrDefault(e.getKey(), 0.0);
        return total;
    }

    /** Coins per hour measured this session, or 0 if there isn't enough data yet. */
    public double coinsPerHour() { return perHour(value()); }

    @Override public String trackerTitle() { return name(); }
    @Override public boolean showing() { return !Config.INSTANCE.disabled.contains(id) && active() && !warped; }
    @Override public void warped() { warped = true; }
    @Override public String headerText() { return Fmt.time(data.activeMs); }
    @Override public boolean recent() { return System.currentTimeMillis() - lastTool < 300_000 && !warped || paused; }
    @Override public boolean paused() { return paused; }
    @Override public void togglePause() { paused = !paused; pausedAt = System.currentTimeMillis(); }

    @Override
    public void resetTracker() {
        data = new Data();
        pet.resetRate();
        shutdown();
    }

    private static int colour(String counter) {
        return counter.contains("Gemstone") || counter.contains("Whispers") ? Ui.PURPLE
                : counter.contains("Glacite") ? Ui.BLUE : counter.contains("Mithril") ? Ui.ACCENT : Ui.WHITE;
    }

    @Override
    public List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        rows.add(Row.section("SESSION", "TOTAL", "PER HOUR"));
        for (String counter : counterNames()) {
            double v = data.counters.getOrDefault(counter, 0.0);
            rows.add(Row.stat(counter, Fmt.num(v), Fmt.num(perHour(v)), colour(counter)));
        }
        rows.add(Row.stat("Profit", Fmt.num(value()), Fmt.num(coinsPerHour()), Ui.GOLD));
        rows.add(Row.value((pet.name == null ? "Pet" : pet.name) + " to 100", pet.eta(), Ui.GREEN));
        String best = dev.everythingsb.features.money.MoneyModule.best(id);
        if (best != null) rows.add(Row.value("Best place", best, Ui.GOLD));
        Ranks.add(rows, skill);
        extraRows(rows);
        if (data.items.isEmpty()) return rows;
        rows.add(Row.line());
        rows.add(Row.section("ITEMS", "COUNT", "VALUE"));
        data.items.entrySet().stream()
                .sorted((a, b) -> Double.compare(price(b.getKey()) * b.getValue(), price(a.getKey()) * a.getValue()))
                .limit(MAX_ITEMS).forEach(e -> {
                    String item = e.getKey();
                    rows.add(Row.stat(Fmt.title(item), Fmt.num(e.getValue()), Fmt.num(price(item) * e.getValue()), Ui.GOLD).onClick(() -> {
                        data.items.remove(item);
                        Config.INSTANCE.hidden.add(id + ":" + item);
                        Config.INSTANCE.save();
                    }));
                });
        if (data.items.size() > MAX_ITEMS) rows.add(Row.tip((data.items.size() - MAX_ITEMS) + " more counted, see /se " + id));
        return rows;
    }

    @Override
    public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {
        node.executes(c -> { Menu.open(skill); return 1; })
            .then(ClientCommands.literal("reset").executes(c -> { resetTracker(); return 1; }))
            .then(ClientCommands.literal("pause").executes(c -> { togglePause(); return 1; }))
            .then(ClientCommands.literal("debug").executes(c -> { debug = !debug; return 1; }));
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page(skill, ui -> {
            ui.header(skill + " profit");
            ui.card("This session", Fmt.num(coinsPerHour()) + "/h",
                    Fmt.num(value()) + " coins from " + data.activeMs / 60_000 + " minutes of " + skill.toLowerCase(),
                    Ui.GOLD, -1);
            double top = Math.max(1, value());
            data.items.entrySet().stream()
                    .sorted((a, b) -> Double.compare(price(b.getKey()) * b.getValue(), price(a.getKey()) * a.getValue()))
                    .forEach(e -> {
                        double total = price(e.getKey()) * e.getValue();
                        ui.card(Fmt.item(e.getKey()), Fmt.num(perHour(total)) + "/h",
                                e.getValue() + " gathered, " + Fmt.num(price(e.getKey())) + " each", Ui.ACCENT,
                                (float) (total / top));
                    });
            ui.button(paused ? "Resume tracker" : "Pause tracker", ">", this::togglePause);
            ui.button("Start a new session", "RESET", this::resetTracker);
            ui.button("Forget past coins per hour", "CLEAR", () -> Rates.forget(id));
            ui.button("Restore removed items", ">",
                    () -> Config.INSTANCE.hidden.removeIf(key -> key.startsWith(id + ":")));
            ui.button("Stop tracking chosen pet", pet.target().isEmpty() ? "none" : pet.target(), pet::clearTarget);
            ui.note("Open your inventory to pause, reset, or click an item to remove it.");
        }));
    }

    @Override public Config.HudPos hudPos() {
        return id.equals("mining") ? Config.INSTANCE.miningHud : Config.INSTANCE.foragingHud;
    }
}
