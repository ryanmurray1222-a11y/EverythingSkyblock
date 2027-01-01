package dev.everythingsb.features.slayer;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.Config;
import dev.everythingsb.util.Fmt;
import dev.everythingsb.util.Nav;
import dev.everythingsb.util.Stacks;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Your slayer boss: health or hits left, laser timer, and arrows to beacons and heads. */
public class SlayerModule implements Module, Tracker {
    private static final Pattern BOSS = Pattern.compile(
            "(Revenant Horror|Atoned Horror|Tarantula Broodfather|Conjoined Brood|Sven Packmaster|Voidgloom Seraph|Inferno Demonlord|Bloodfiend)( [IV]+)?");
    private static final Pattern HEALTH = Pattern.compile("([\\d,.]+[kKmMbB]?)(?:/[\\d,.]+[kKmMbB]?)?\\s*❤");
    private static final Pattern HITS = Pattern.compile("(\\d+) Hits?");
    private static final Pattern SHIELD = Pattern.compile("(ASHEN|SPIRIT|CRYSTAL|AURIC)\\s*♨?\\s*(\\d*)");
    private static final Pattern CUE = Pattern.compile("(TWINCLAWS|MANIA|ICHOR)\\s*([\\d.]+s)?");
    private static final Pattern CLOCK = Pattern.compile("^\\d{1,2}:\\d\\d$");
    /** Skin of the Voidgloom's Nukekubi heads. */
    private static final String HEAD_SKIN = "eb07594e2df273921a77c101d0bfdfa1115abed5b9b2029eb496ceba9bdbb4b3";
    private static final double LASER_SECONDS = 8.2, BEACON_SECONDS = 5;

    private static final Pattern PROGRESS = Pattern.compile("([\\d,.]+[kKmM]?)\\s*/\\s*([\\d,.]+[kKmM]?)\\)?\\s*(Kills|Combat XP)");

    private String boss, shield = "", cue = "", clock = "";
    private double health, maxHealth, laser = -1;
    private int hits, maxHits, bossId = -1, ticks;
    private long lastSeen;
    private final Map<BlockPos, Long> beacons = new HashMap<>();
    private ArmorStand thrown;
    private final List<ArmorStand> heads = new ArrayList<>();
    private String quest, progress = "";
    private float done = -1;
    private boolean frameLines = true;
    private final Map<Integer, Boolean> headCache = new HashMap<>();

    @Override public String id() { return "slayer"; }
    @Override public String name() { return "Slayer Helper"; }

    @Override
    public void tick(Minecraft mc) {
        if (!frameLines) drawLines(mc, 1);
        if (++ticks % 10 == 0) readQuest(mc);
        if (ticks % 2 != 0) return;
        List<Entity> named = new ArrayList<>();
        List<ArmorStand> stands = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e.distanceTo(mc.player) > 50) continue;
            if (e instanceof ArmorStand stand) stands.add(stand);
            if (e.getCustomName() != null) named.add(e);
        }
        Entity tag = findBoss(mc, named);
        if (tag == null) {
            if (System.currentTimeMillis() - lastSeen > 2000) clear();
            return;
        }
        lastSeen = System.currentTimeMillis();
        readBoss(tag, named);
        readLaser(mc, tag);
        if (boss.startsWith("Voidgloom")) readEnderman(mc, stands);
    }

    private static String text(Entity e) { return Stacks.clean(e.getCustomName().getString()); }

    /** Your own boss if its "Spawned by" line names you, or else the closest one that isn't marked as someone else's. */
    private static Entity findBoss(Minecraft mc, List<Entity> named) {
        String me = mc.player.getName().getString().toLowerCase();
        Entity best = null;
        boolean bestMine = false;
        for (Entity e : named) {
            String line = text(e);
            if (!BOSS.matcher(line).find()) continue;
            Entity owner = null;
            for (Entity o : named)
                if (near(o, e) && text(o).toLowerCase().contains("spawned by") && (owner == null || flat(o, e) < flat(owner, e))) owner = o;
            boolean mine = owner != null && text(owner).toLowerCase().contains(me);
            if (!mine && (owner != null || e.distanceTo(mc.player) > 25
                    || !HEALTH.matcher(line).find() && !HITS.matcher(line).find())) continue;
            if (best == null || mine && !bestMine || mine == bestMine && e.distanceTo(mc.player) < best.distanceTo(mc.player)) {
                best = e;
                bestMine = mine;
            }
        }
        return best;
    }

    private static double flat(Entity a, Entity b) { return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ()); }

    /** The quest from the scoreboard, or the tab list where Hypixel leaves it off the scoreboard. */
    private void readQuest(Minecraft mc) {
        List<String> lines = new ArrayList<>();
        var board = mc.level.getScoreboard();
        for (var holder : board.getTrackedPlayers()) {
            var team = board.getPlayersTeam(holder.getScoreboardName());
            if (team != null) lines.add(Stacks.clean(team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString()));
        }
        if (mc.getConnection() != null) for (var p : mc.getConnection().getListedOnlinePlayers())
            if (p.getTabListDisplayName() != null) lines.add(Stacks.clean(p.getTabListDisplayName().getString()));
        quest = null;
        progress = "";
        done = -1;
        // the scoreboard has the quest under "Slayer Quest", the tab widget under "Slayer:"
        if (lines.stream().noneMatch(l -> l.contains("Slayer Quest") || l.startsWith("Slayer"))) return;
        for (String line : lines) {
            Matcher b = BOSS.matcher(line), m = PROGRESS.matcher(line);
            if (quest == null && b.find()) quest = b.group();
            if (line.contains("Slay the boss")) progress = "Slay the boss!";
            else if (line.contains("Boss slain")) progress = "Boss slain!";
            else if (m.find()) {
                progress = m.group(1) + "/" + m.group(2) + " " + m.group(3);
                done = (float) (amount(m.group(1)) / Math.max(1, amount(m.group(2))));
            }
        }
    }

    /** Called every frame (or every tick as a backup): a line from your crosshair to each beacon and head. */
    private void drawLines(Minecraft mc, float partial) {
        if (boss == null || !Config.INSTANCE.slayerLines || mc.player == null || Config.INSTANCE.disabled.contains(id())) return;
        Vec3 from = mc.player.getEyePosition(partial).add(mc.player.getViewVector(partial).scale(2));
        for (BlockPos p : beacons.keySet()) line(from, new Vec3(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5), Ui.RED);
        if (thrown != null) line(from, thrown.getPosition(partial).add(0, 1.7, 0), Ui.GOLD);
        for (ArmorStand h : heads) line(from, h.getPosition(partial).add(0, 1.7, 0), Ui.BLUE);
    }

    private static void line(Vec3 from, Vec3 to, int color) { Gizmos.line(from, to, color, 4).setAlwaysOnTop(); }

    @Override
    public void init() {
        LevelExtractionEvents.END_EXTRACTION.register(context -> {
            if (!frameLines || boss == null) return;
            try (var ignored = context.levelRenderer().collectPerFrameRenderThreadGizmos()) {
                drawLines(Minecraft.getInstance(), context.deltaTracker().getGameTimeDeltaPartialTick(false));
            } catch (Exception e) {
                frameLines = false; // draw once a tick instead
                System.err.println("[everythingsb] slayer lines: " + e);
            }
        });
    }

    /** /se slayer debug copies what the mod can see, for fixing detection. */
    @Override
    public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {
        node.executes(c -> { Menu.open("Slayer"); return 1; }).then(ClientCommands.literal("debug").executes(c -> {
            Minecraft mc = Minecraft.getInstance();
            StringBuilder out = new StringBuilder("boss=" + boss + " quest=" + quest + " progress=" + progress + " beacons=" + beacons.size()
                    + " heads=" + heads.size() + " frameLines=" + frameLines);
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e == mc.player || e.distanceTo(mc.player) > 15) continue;
                out.append("\n").append(e.getClass().getSimpleName()).append(" ").append((int) e.distanceTo(mc.player)).append("m ")
                        .append(e.getCustomName() == null ? "" : text(e));
                if (e instanceof ArmorStand s && !s.getItemBySlot(EquipmentSlot.HEAD).isEmpty())
                    out.append(" wears ").append(Stacks.name(s.getItemBySlot(EquipmentSlot.HEAD))).append(" ").append(skinId(s.getItemBySlot(EquipmentSlot.HEAD)));
            }
            mc.keyboardHandler.setClipboard(out.toString());
            dev.everythingsb.util.Commands.say("Copied what's around you. Paste it into your bug report.");
            return 1;
        }));
    }

    private static String skinId(ItemStack head) {
        Matcher m = Pattern.compile("texture/([0-9a-f]{20,})").matcher(skin(head));
        return m.find() ? m.group(1) : "";
    }

    @Override
    public List<Page> pages() {
        return List.of(new Page("Slayer", ui -> {
            Config c = Config.INSTANCE;
            ui.header("Slayer helper");
            ui.toggle("Lines to beacons and heads", c.slayerLines, () -> c.slayerLines = !c.slayerLines);
            ui.note("Red lines go to beacons on the ground, gold to one still in the air, blue to heads. They show through walls.");
            ui.line("Quest", quest == null ? "none seen" : quest, Ui.WHITE);
            ui.line("Boss", boss == null ? "none seen" : boss, Ui.WHITE);
            ui.note("If your boss is next to you and not seen here, run /se slayer debug beside it and send what it copies with your bug report.");
        }));
    }

    private void clear() {
        boss = null; bossId = -1; laser = -1; thrown = null;
        beacons.clear(); heads.clear(); headCache.clear();
    }

    private static boolean near(Entity a, Entity b) {
        return flat(a, b) < 2 && Math.abs(a.getY() - b.getY()) < 4;
    }

    private void readBoss(Entity tag, List<Entity> named) {
        String text = text(tag);
        Matcher m = BOSS.matcher(text);
        m.find();
        if (tag.getId() != bossId) { bossId = tag.getId(); maxHealth = 0; maxHits = 0; }
        boss = m.group();
        Matcher hp = HEALTH.matcher(text), hit = HITS.matcher(text);
        if (hit.find()) {
            int now = Integer.parseInt(hit.group(1));
            // a new hits phase starts from full again
            if (hits == 0 || now > hits + 5) maxHits = now;
            maxHits = Math.max(maxHits, now);
            hits = now;
        } else {
            hits = 0;
            if (hp.find()) { health = amount(hp.group(1)); maxHealth = Math.max(maxHealth, health); }
        }
        shield = cue = clock = "";
        for (Entity s : named) {
            if (!near(s, tag)) continue;
            String line = text(s);
            Matcher a = SHIELD.matcher(line), c = CUE.matcher(line);
            if (a.find()) shield = a.group(1) + (a.group(2).isEmpty() ? "" : " " + a.group(2));
            if (c.find()) cue = c.group(1) + (c.group(2) == null ? "" : " " + c.group(2));
            if (CLOCK.matcher(line).matches()) clock = line;
        }
    }

    private static double amount(String s) {
        boolean b = s.toLowerCase().endsWith("b");
        return dev.everythingsb.util.Pet.number(b ? s.substring(0, s.length() - 1) : s) * (b ? 1e9 : 1);
    }

    /** During the laser phase the Voidgloom sits on a hidden entity, so that entity's age is the timer. */
    private void readLaser(Minecraft mc, Entity tag) {
        laser = -1;
        if (!boss.startsWith("Voidgloom")) return;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof ArmorStand || e == mc.player || e.getVehicle() == null || !near(e, tag)) continue;
            laser = LASER_SECONDS - e.getVehicle().tickCount / 20.0;
        }
    }

    private void readEnderman(Minecraft mc, List<ArmorStand> stands) {
        heads.clear();
        thrown = null;
        for (ArmorStand s : stands) {
            ItemStack worn = s.getItemBySlot(EquipmentSlot.HEAD);
            if (worn.isEmpty()) continue;
            if (worn.getItem() == Items.BEACON) thrown = s;
            else if (worn.getItem() == Items.PLAYER_HEAD && headCache.computeIfAbsent(s.getId(), k -> skin(worn).contains(HEAD_SKIN)))
                heads.add(s);
        }
        heads.sort(Comparator.comparingDouble((ArmorStand h) -> h.distanceTo(Minecraft.getInstance().player)));
        if (ticks % 4 != 0) return;
        Set<BlockPos> found = new HashSet<>();
        int px = (int) Math.floor(mc.player.getX()), py = (int) Math.floor(mc.player.getY()), pz = (int) Math.floor(mc.player.getZ());
        for (int x = -14; x <= 14; x++) for (int y = -6; y <= 6; y++) for (int z = -14; z <= 14; z++) {
            BlockPos pos = new BlockPos(px + x, py + y, pz + z);
            if (mc.level.getBlockState(pos).getBlock() == Blocks.BEACON) found.add(pos);
        }
        beacons.keySet().retainAll(found);
        found.forEach(p -> beacons.putIfAbsent(p, System.currentTimeMillis()));
    }

    /** The skin link of a player head, or "". */
    private static String skin(ItemStack head) {
        var profile = head.get(DataComponents.PROFILE);
        if (profile == null) return "";
        String raw = ResolvableProfile.CODEC.encodeStart(NbtOps.INSTANCE, profile).result().map(Object::toString).orElse("");
        Matcher m = Pattern.compile("[A-Za-z0-9+/=]{60,}").matcher(raw);
        StringBuilder out = new StringBuilder(raw);
        while (m.find()) {
            try { out.append(new String(Base64.getDecoder().decode(m.group()), java.nio.charset.StandardCharsets.UTF_8)); }
            catch (IllegalArgumentException ignored) {} // a signature, not the skin
        }
        return out.toString();
    }

    @Override public String trackerTitle() { return boss != null ? boss : quest != null ? quest : "Slayer"; }
    @Override public String headerText() { return clock; }
    @Override public int accent() { return Ui.PURPLE; }
    @Override public Config.HudPos hudPos() { return Config.INSTANCE.slayerHud; }
    @Override public boolean showing() { return boss != null || quest != null; }
    @Override public boolean recent() { return false; }
    @Override public boolean paused() { return false; }
    @Override public void togglePause() {}
    @Override public void resetTracker() {}

    @Override
    public List<Row> rows() {
        if (boss == null && quest != null) return List.of(done >= 0 ? Row.bar("To spawn", progress, Ui.GREEN, done)
                : Row.value("Quest", progress.isEmpty() ? "started" : progress, Ui.GREEN));
        if (boss == null) return List.of(Row.bar("Health", "150M", Ui.GREEN, 0.7f), Row.bar("Laser", "5.2s", Ui.RED, 0.6f),
                Row.value("Beacon 3.1s", "↖ 6m", Ui.BLUE), Row.value("Head", "→ 4m", Ui.GOLD));
        List<Row> rows = new ArrayList<>();
        if (hits > 0) rows.add(Row.bar("Hits left", hits + "/" + maxHits, Ui.PURPLE, hits / (float) Math.max(1, maxHits)));
        else if (maxHealth > 0) {
            float left = (float) (health / maxHealth);
            rows.add(Row.bar("Health", Fmt.num(health), left > 0.5 ? Ui.GREEN : left > 0.2 ? Ui.GOLD : Ui.RED, left));
            if (boss.startsWith("Bloodfiend") && left <= 0.2) rows.add(Row.value("STEAK STAKE", "NOW", Ui.RED));
        }
        if (laser > 0) rows.add(Row.bar("Laser", String.format("%.1fs", laser), Ui.RED, (float) (laser / LASER_SECONDS)));
        if (!shield.isEmpty()) rows.add(Row.value("Attunement", shield, Ui.GOLD));
        if (!cue.isEmpty()) rows.add(Row.value("Attack", cue, Ui.RED));
        if (thrown != null) rows.add(Row.value("Beacon in the air", Nav.to(thrown.getX(), thrown.getY() + 1.7, thrown.getZ()), Ui.GOLD));
        beacons.forEach((p, since) -> rows.add(Row.value(
                String.format("Beacon %.1fs", Math.max(0, BEACON_SECONDS - (System.currentTimeMillis() - since) / 1000.0)),
                Nav.to(p.getX() + 0.5, p.getY(), p.getZ() + 0.5), Ui.RED)));
        for (ArmorStand h : heads.subList(0, Math.min(3, heads.size()))) rows.add(Row.value("Head", Nav.to(h.getX(), h.getY() + 1.7, h.getZ()), Ui.BLUE));
        if (heads.size() > 3) rows.add(Row.value("More heads", String.valueOf(heads.size() - 3), Ui.BLUE));
        return rows;
    }
}
