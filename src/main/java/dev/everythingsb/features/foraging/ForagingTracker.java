package dev.everythingsb.features.foraging;

import com.google.gson.Gson;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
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

/** Shows while you hold an axe and for 15 seconds after. */
public class ForagingTracker implements Module {
    private static class Data {
        Map<String, Long> items = new LinkedHashMap<>();
        double xp, hotf, forest, desert, essence;
        long activeMs;
    }

    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("everythingsb_foraging.json");
    private static final Pattern SKILL = Pattern.compile("\\+([\\d,.]+) Foraging \\(([^)]+)\\)");
    private static final Pattern HOTF = Pattern.compile("\\+?([\\d,]+) (?:HOTF|HotF|Heart of the Forest) (?:XP|EXP|Exp)");
    private static final Pattern WHISPERS = Pattern.compile("\\+?([\\d,]+) (Forest|Desert) Whispers");
    private static final Pattern ESSENCE = Pattern.compile("\\+?([\\d,]+)x? Forest Essence|Forest Essence x([\\d,]+)");
    private static final Pattern TAB_WHISPERS = Pattern.compile("^(Forest|Desert) Whispers: ([\\d,]+)");
    private static final Pattern SACK = Pattern.compile("\\+([\\d,]+) (.+?) \\(.*Sack");

    private Data data = new Data();
    private final Pet pet = new Pet("foraging", () -> data.activeMs);
    private final Map<String, Double> tabTotals = new HashMap<>();
    private Map<String, Integer> inventory;
    private Object world;
    private long lastAxe, lastSkillAt, worldJoined, lastTick = System.currentTimeMillis();
    private String lastSkill = "";
    private double lastXpTotal = -1;
    private int ticks;
    private boolean debug;

    @Override public String id() { return "foraging"; }
    @Override public String name() { return "Foraging Tracker"; }
    @Override public Collection<String> priceIds() { return data.items.keySet(); }

    @Override
    public void init() {
        try {
            if (Files.exists(FILE)) data = new Gson().fromJson(Files.readString(FILE), Data.class);
        } catch (Exception e) {
            System.err.println("[everythingsb] bad foraging file: " + e);
        }
        pet.resetRate();
        pet.registerPicker(InputConstants.KEY_O);
    }

    @Override
    public void shutdown() {
        try { Files.writeString(FILE, new Gson().toJson(data)); }
        catch (Exception e) { System.err.println("[everythingsb] foraging save failed: " + e); }
    }

    private boolean active() { return System.currentTimeMillis() - lastAxe < 15_000; }

    private static boolean wanted(String id) {
        return id.contains("LOG") || id.startsWith("FIG") || id.contains("_FIG") || id.contains("MANG")
                || id.contains("HELIX") || id.equals("TENDER_WOOD") || id.equals("STRETCHING_STICKS");
    }

    @Override
    public void tick(Minecraft mc) {
        long now = System.currentTimeMillis(), elapsed = Math.min(now - lastTick, 1000);
        lastTick = now;
        if (world != mc.level) { world = mc.level; worldJoined = now; inventory = null; }
        String held = mc.player.getMainHandItem().getHoverName().getString();
        if (held.matches(".*(\\bAxe\\b|Hew|Treecapitator|Chopper).*")) lastAxe = now;
        if (active()) data.activeMs += elapsed;

        Map<String, Integer> current = new HashMap<>();
        for (ItemStack stack : mc.player.getInventory().getNonEquipmentItems()) {
            if (stack.isEmpty()) continue;
            var custom = stack.get(DataComponents.CUSTOM_DATA);
            String id = custom == null ? "" : custom.copyTag().getStringOr("id", "");
            if (id.isEmpty()) id = Items.idFor(stack.getHoverName().getString());
            if (wanted(id)) current.merge(id, stack.getCount(), Integer::sum);
        }
        if (inventory != null && active() && mc.gui.screen() == null && now - worldJoined > 5000) {
            current.forEach((id, n) -> {
                int gain = n - inventory.getOrDefault(id, 0);
                if (gain > 0) data.items.merge(id, (long) gain, Long::sum);
            });
        }
        inventory = current;
        if (++ticks % 20 == 0) readTab(mc);
        if (ticks % 1200 == 0) shutdown();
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
            Matcher m = TAB_WHISPERS.matcher(line);
            if (!m.find()) continue;
            double total = Pet.number(m.group(2));
            Double before = tabTotals.put(m.group(1), total);
            if (before != null && total > before && active()) addWhispers(m.group(1), total - before);
        }
    }

    private void addWhispers(String kind, double n) {
        if (kind.equals("Forest")) data.forest += n; else data.desert += n;
    }

    @Override
    public void chat(Component message, boolean overlay) {
        String text = strip(message.getString());
        if (overlay) {
            Matcher m = SKILL.matcher(text);
            if (m.find()) skillXp(m);
            return;
        }
        // player chat has a colon after the name, so ignore it
        if (System.currentTimeMillis() - lastAxe > 30_000 || text.matches("^[^\\n]{0,40}\\w: .*")) return;
        Set<String> parts = new LinkedHashSet<>();
        parts.add(text);
        hovers(message, parts);
        if (text.startsWith("[Sacks]")) {
            for (String part : parts) {
                Matcher s = SACK.matcher(part);
                while (s.find()) {
                    String id = Items.idFor(s.group(2));
                    if (wanted(id)) data.items.merge(id, (long) Pet.number(s.group(1)), Long::sum);
                }
            }
            return;
        }
        String all = String.join("\n", parts);
        if (debug) Minecraft.getInstance().player.sendSystemMessage(Component.literal("[SE] read: " + all.replace("\n", " | ")));
        for (Matcher m = HOTF.matcher(all); m.find(); ) data.hotf += Pet.number(m.group(1));
        for (Matcher m = ESSENCE.matcher(all); m.find(); ) data.essence += Pet.number(m.group(1) != null ? m.group(1) : m.group(2));
        // the tab list total is used instead when it's there, to avoid counting twice
        for (Matcher m = WHISPERS.matcher(all); m.find(); )
            if (!tabTotals.containsKey(m.group(2))) addWhispers(m.group(2), Pet.number(m.group(1)));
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
        data.xp += add;
    }

    private static void hovers(Component c, Set<String> out) {
        if (c.getStyle().getHoverEvent() instanceof HoverEvent.ShowText show) out.add(strip(show.value().getString()));
        for (Component child : c.getSiblings()) hovers(child, out);
    }

    private static String strip(String s) { return s.replaceAll("§.", ""); }

    private String rate(double v) {
        double perHour = data.activeMs < 30_000 ? 0 : v / (data.activeMs / 3_600_000.0);
        return String.format("%,.0f §7(%,.0f/h)", v, perHour);
    }

    @Override
    public void hud(GuiGraphicsExtractor g, Minecraft mc) {
        if (!active()) return;
        List<String> lines = new ArrayList<>();
        lines.add("§a§lForaging Tracker");
        lines.add("Foraging XP: §a" + rate(data.xp));
        lines.add("HOTF XP: §b" + rate(data.hotf));
        lines.add("Forest Whispers: §2" + rate(data.forest));
        lines.add("Desert Whispers: §6" + rate(data.desert));
        lines.add("Forest Essence: §d" + rate(data.essence));
        lines.add((pet.name == null ? "Pet" : pet.name) + " to 100: §a" + pet.eta());
        double value = 0;
        for (var e : data.items.entrySet()) {
            lines.add("§7" + e.getKey().replace('_', ' ').toLowerCase() + ": §f" + rate(e.getValue()));
            value += Math.max(0, Prices.get(e.getKey(), Config.INSTANCE.priceMode)) * e.getValue();
        }
        lines.add("Value: §6" + rate(value));
        var pos = Config.INSTANCE.foragingHud;
        int width = lines.stream().mapToInt(mc.font::width).max().orElse(0);
        g.pose().pushMatrix();
        g.pose().translate(pos.x, pos.y);
        g.pose().scale(pos.scale, pos.scale);
        g.fill(-3, -3, width + 3, lines.size() * 10 + 1, 0x90000000);
        for (int i = 0; i < lines.size(); i++) g.text(mc.font, lines.get(i), 0, i * 10, 0xFFFFFFFF, true);
        g.pose().popMatrix();
    }

    private void reset() {
        data = new Data();
        pet.resetRate();
        shutdown();
    }

    @Override
    public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {
        node.executes(c -> { Menu.open("Foraging"); return 1; })
            .then(ClientCommands.literal("reset").executes(c -> { reset(); return 1; }))
            .then(ClientCommands.literal("debug").executes(c -> { debug = !debug; return 1; }));
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Foraging", ui -> {
            ui.header("Foraging tracker");
            ui.button("Start a new session", "RESET", this::reset);
            ui.button("Stop tracking chosen pet", pet.target().isEmpty() ? "none" : pet.target(), pet::clearTarget);
            ui.note("Pick a pet: hover it in your Pets menu and press O (P is for fishing).");
        }));
    }
}
