package dev.everythingsb.features.slayer;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.Config;
import dev.everythingsb.util.Fmt;
import dev.everythingsb.util.Nav;
import dev.everythingsb.util.Stacks;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.Blocks;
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

    private record Spot(double x, double y, double z) {}

    private String boss, shield = "", cue = "", clock = "";
    private double health, maxHealth, laser = -1;
    private int hits, maxHits, bossId = -1, ticks;
    private long lastSeen;
    private final Map<BlockPos, Long> beacons = new HashMap<>();
    private Spot thrown;
    private final List<Spot> heads = new ArrayList<>();
    private final Map<Integer, Boolean> headCache = new HashMap<>();

    @Override public String id() { return "slayer"; }
    @Override public String name() { return "Slayer Helper"; }

    @Override
    public void tick(Minecraft mc) {
        if (++ticks % 2 != 0) return;
        String me = mc.player.getName().getString();
        List<ArmorStand> stands = new ArrayList<>();
        ArmorStand owner = null;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof ArmorStand stand) || e.distanceTo(mc.player) > 50) continue;
            stands.add(stand);
            if (e.getCustomName() != null && Stacks.clean(e.getCustomName().getString()).equals("Spawned by: " + me)
                    && (owner == null || e.distanceTo(mc.player) < owner.distanceTo(mc.player))) owner = stand;
        }
        ArmorStand tag = null;
        if (owner != null) for (ArmorStand s : stands)
            if (near(s, owner) && s.getCustomName() != null && BOSS.matcher(Stacks.clean(s.getCustomName().getString())).find()) tag = s;
        if (tag == null) {
            if (System.currentTimeMillis() - lastSeen > 2000) clear();
            return;
        }
        lastSeen = System.currentTimeMillis();
        readBoss(tag, stands);
        readLaser(mc, tag);
        if (boss.startsWith("Voidgloom")) readEnderman(mc, stands);
    }

    private void clear() {
        boss = null; bossId = -1; laser = -1; thrown = null;
        beacons.clear(); heads.clear(); headCache.clear();
    }

    private static boolean near(Entity a, Entity b) {
        return Math.abs(a.getX() - b.getX()) < 1.5 && Math.abs(a.getZ() - b.getZ()) < 1.5 && Math.abs(a.getY() - b.getY()) < 4;
    }

    private void readBoss(ArmorStand tag, List<ArmorStand> stands) {
        String text = Stacks.clean(tag.getCustomName().getString());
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
            if (hp.find()) { health = coins(hp.group(1)); maxHealth = Math.max(maxHealth, health); }
        }
        shield = cue = clock = "";
        for (ArmorStand s : stands) {
            if (!near(s, tag) || s.getCustomName() == null) continue;
            String line = Stacks.clean(s.getCustomName().getString());
            Matcher a = SHIELD.matcher(line), c = CUE.matcher(line);
            if (a.find()) shield = a.group(1) + (a.group(2).isEmpty() ? "" : " " + a.group(2));
            if (c.find()) cue = c.group(1) + (c.group(2) == null ? "" : " " + c.group(2));
            if (CLOCK.matcher(line).matches()) clock = line;
        }
    }

    private static double coins(String s) {
        boolean b = s.toLowerCase().endsWith("b");
        return dev.everythingsb.util.Pet.number(b ? s.substring(0, s.length() - 1) : s) * (b ? 1e9 : 1);
    }

    /** During the laser phase the Voidgloom sits on a hidden entity, so that entity's age is the timer. */
    private void readLaser(Minecraft mc, ArmorStand tag) {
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
            if (worn.getItem() == Items.BEACON) thrown = new Spot(s.getX(), s.getY() + 1.5, s.getZ());
            else if (worn.getItem() == Items.PLAYER_HEAD && headCache.computeIfAbsent(s.getId(), k -> skin(worn).contains(HEAD_SKIN)))
                heads.add(new Spot(s.getX(), s.getY() + 1.5, s.getZ()));
        }
        heads.sort(Comparator.comparingDouble(h -> Nav.distance(h.x(), h.y(), h.z())));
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

    @Override public String trackerTitle() { return boss == null ? "Slayer" : boss; }
    @Override public String headerText() { return clock; }
    @Override public int accent() { return Ui.PURPLE; }
    @Override public Config.HudPos hudPos() { return Config.INSTANCE.slayerHud; }
    @Override public boolean showing() { return boss != null; }
    @Override public boolean recent() { return false; }
    @Override public boolean paused() { return false; }
    @Override public void togglePause() {}
    @Override public void resetTracker() {}

    @Override
    public List<Row> rows() {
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
        if (thrown != null) rows.add(Row.value("Beacon in the air", Nav.to(thrown.x(), thrown.y(), thrown.z()), Ui.GOLD));
        beacons.forEach((p, since) -> rows.add(Row.value(
                String.format("Beacon %.1fs", Math.max(0, BEACON_SECONDS - (System.currentTimeMillis() - since) / 1000.0)),
                Nav.to(p.getX() + 0.5, p.getY(), p.getZ() + 0.5), Ui.RED)));
        for (Spot h : heads.subList(0, Math.min(3, heads.size()))) rows.add(Row.value("Head", Nav.to(h.x(), h.y(), h.z()), Ui.BLUE));
        if (heads.size() > 3) rows.add(Row.value("More heads", String.valueOf(heads.size() - 3), Ui.BLUE));
        return rows;
    }
}
