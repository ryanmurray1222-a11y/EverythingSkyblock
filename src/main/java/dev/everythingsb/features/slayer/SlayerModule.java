package dev.everythingsb.features.slayer;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.features.dungeon.Draw;
import dev.everythingsb.util.Commands;
import dev.everythingsb.util.Config;
import dev.everythingsb.util.Fmt;
import dev.everythingsb.util.Gains;
import dev.everythingsb.util.Market;
import dev.everythingsb.util.Nav;
import dev.everythingsb.util.Place;
import dev.everythingsb.util.Rates;
import dev.everythingsb.util.Shards;
import dev.everythingsb.util.SkillXp;
import dev.everythingsb.util.Stash;
import dev.everythingsb.util.Stacks;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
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
            "((?:Riftstalker )?(?:Revenant Horror|Atoned Horror|Tarantula Broodfather|Conjoined Brood|Sven Packmaster|Voidgloom Seraph|Inferno Demonlord|Bloodfiend))( [IV]+)?");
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
    private final List<ArmorStand> heads = new ArrayList<>(), sacs = new ArrayList<>();
    private String quest, progress = "";
    private float done = -1;
    private boolean frameLines = true;
    /** Usual price of tiers 1 to 5. */
    private static final double[] COST = {2_000, 7_500, 20_000, 50_000, 100_000};
    private static final Pattern SPLASH = Pattern.compile("^[^\\w,:/]*([\\d,]{2,})[^\\w,:/]*$");
    private final Map<String, Config.SlayerStat> session = new HashMap<>();
    private final Gains gains = new Gains();
    private final SkillXp xp = new SkillXp("Combat");
    private final Stash.Share stash = new Stash.Share();
    private long active;
    private final Set<Integer> splashes = new HashSet<>();
    private boolean running, sawStart, paused;
    private long workedAt, bossAt, spawnMs, lastCount, spentAt;
    private double spent, lastPurse = -1, bossDamage, guessed;
    private long startedAt;
    private final Map<Integer, Boolean> headCache = new HashMap<>();

    @Override public String id() { return "slayer"; }
    @Override public String name() { return "Slayer Helper"; }

    @Override
    public void tick(Minecraft mc) {
        if (!frameLines) drawLines(mc, 1);
        if (++ticks % 10 == 0) { count(mc); readQuest(); }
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
        double before = health;
        boolean fresh = tag.getId() != bossId;
        readBoss(tag, named);
        fight(before, fresh);
        readLaser(mc, tag);
        if (boss.startsWith("Voidgloom")) readEnderman(mc, stands);
        readSacs(mc, tag, stands, named);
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

    /** The quest from the scoreboard, or the tab widget where Hypixel leaves it off the scoreboard. */
    private void readQuest() {
        List<String> lines = Place.board;
        if (lines.stream().noneMatch(l -> l.contains("Slayer Quest"))) {
            List<String> tab = Place.tab;
            int at = -1;
            for (int i = 0; i < tab.size(); i++) if (tab.get(i).startsWith("Slayer")) at = i;
            lines = at < 0 ? List.of() : tab.subList(at, Math.min(tab.size(), at + 4));
        }
        String before = progress, name = null;
        progress = "";
        done = -1;
        for (String line : lines) {
            Matcher b = BOSS.matcher(line), m = PROGRESS.matcher(line);
            if (name == null && b.find()) name = b.group();
            if (line.contains("Slay the boss")) progress = "Slay the boss!";
            else if (line.contains("Boss slain")) progress = "Boss slain!";
            else if (m.find()) {
                progress = m.group(1) + "/" + m.group(2) + " " + m.group(3);
                done = (float) (amount(m.group(1)) / Math.max(1, amount(m.group(2))));
            }
        }
        boolean same = name != null && name.equals(quest);
        quest = name;
        if (quest == null) { running = false; return; }
        // only killing the right mob moves the quest forward
        if (same && done >= 0 && !progress.equals(before)) workedAt = System.currentTimeMillis();
        if (!running && done >= 0) start(same || done < 0.05);
        if (running && progress.equals("Boss slain!")) end(true);
    }

    /** whole: the quest was seen from its beginning, so its spawn time and price count. */
    private void start(boolean whole) {
        running = true;
        sawStart = whole;
        bossAt = 0;
        spawnMs = 0;
        bossDamage = 0;
        if (!whole) return;
        double usual = COST[Math.clamp(Stacks.level(quest.substring(quest.lastIndexOf(' ') + 1)), 1, 5) - 1];
        // what actually left your purse, so discounts count
        double paid = System.currentTimeMillis() - spentAt < 8000 && spent >= usual * 0.3 && spent <= usual * 1.05 ? spent : usual;
        boolean motes = quest.contains("Bloodfiend");
        // the purse can update just after the quest does
        guessed = motes || paid != usual ? 0 : usual;
        startedAt = System.currentTimeMillis();
        // vampire quests are paid in motes
        each(s -> { s.started++; s.cost += motes ? 0 : paid; });
    }

    private void end(boolean won) {
        if (!running) return;
        running = false;
        workedAt = System.currentTimeMillis();
        long fight = bossAt == 0 ? 0 : Math.max(0, lastSeen - bossAt);
        each(s -> {
            if (!won) { s.fails++; return; }
            s.kills++;
            if (fight > 0) { s.killMs += fight; s.damage += bossDamage; s.damageMs += fight; s.ownMs += fight; }
        });
        if (won && fight > 0) announce(fight);
    }

    /** Kill time in chat, and whether it's your best. */
    private void announce(long fight) {
        var life = Config.INSTANCE.progress.slayers.get(quest != null ? quest : boss);
        if (life == null) return;
        long best = life.bestMs;
        boolean record = best == 0 || fight < best;
        each(s -> { if (s.bestMs == 0 || fight < s.bestMs) s.bestMs = fight; });
        Config.INSTANCE.save();
        Commands.say("§d" + (quest != null ? quest : boss) + " §7down in §f" + seconds(fight) + (record
                ? best == 0 ? " §a(first time recorded)" : " §a§lNEW BEST! §7(was " + seconds(best) + ")" : " §7(best " + seconds(best) + ")")
                + (ownFight > 0 ? " §7with §c" + Fmt.num(ownFight / (fight / 1000.0)) + " §7DPS" : ""));
    }

    private static String seconds(long ms) { return String.format("%.1fs", ms / 1000.0); }

    /** From your average spawn and kill times, or 0. */
    private static double killsPerHour(Config.SlayerStat s) {
        if (s.kills == 0 || s.spawns == 0) return 0;
        return 3_600_000.0 / Math.max(1000, s.spawnMs / (double) s.spawns + s.killMs / (double) s.kills);
    }

    // ---- your own hits
    private long attackedAt;
    private double ownFight, topHit;
    private static final Pattern CRIT = Pattern.compile("[✧✯]");

    /** New damage numbers around the boss. Only ones right after your own attack count. */
    private void hits(List<Double> crits, List<Double> plain) {
        List<Double> all = crits.isEmpty() ? plain : crits;
        if (all.isEmpty() || System.currentTimeMillis() - attackedAt > 600) return;
        double best = Collections.max(all);
        topHit = Math.max(topHit, best);
        // burning, poison and other small ticks aren't hits
        if (best < topHit * 0.25) return;
        double sum = all.stream().filter(d -> d >= best * 0.4).mapToDouble(d -> d).sum();
        ownFight += sum;
        each(s -> { s.ownHits++; s.ownHitDamage += best; s.ownDamage += sum; });
    }

    /** Bows and abilities don't hit an entity directly, so those count while you aim at the boss and use them. */
    private void aiming(Minecraft mc, Entity tag) {
        if (!mc.options.keyUse.isDown()) return;
        Vec3 eye = mc.player.getEyePosition(1), look = mc.player.getViewVector(1);
        double x = tag.getX() - eye.x, y = tag.getY() - 1 - eye.y, z = tag.getZ() - eye.z, far = Math.sqrt(x * x + y * y + z * z);
        if (far < 4 || (x * look.x + y * look.y + z * look.z) / far > 0.94) attackedAt = System.currentTimeMillis();
    }

    private void each(java.util.function.Consumer<Config.SlayerStat> change) {
        String name = quest != null ? quest : boss;
        if (name == null) return;
        change.accept(session.computeIfAbsent(name, k -> new Config.SlayerStat()));
        change.accept(Config.INSTANCE.progress.slayers.computeIfAbsent(name, k -> new Config.SlayerStat()));
    }

    /** On while your kills move the quest forward or your boss is up. */
    private boolean working() {
        if (Place.dungeon && !Config.INSTANCE.slayerInDungeons) return false;
        return boss != null || quest != null && System.currentTimeMillis() - workedAt < 45_000;
    }

    private void count(Minecraft mc) {
        long now = System.currentTimeMillis(), elapsed = Math.min(1000, now - lastCount);
        lastCount = now;
        double purse = Place.purse;
        if (purse >= 0 && lastPurse >= 0 && purse != lastPurse) {
            double change = purse - lastPurse;
            if (change < 0) {
                spent = -change;
                spentAt = now;
                if (guessed > 0 && now - startedAt < 5000 && spent >= guessed * 0.3 && spent <= guessed * 1.05) {
                    double fix = spent - guessed;
                    guessed = 0;
                    each(s -> s.cost += fix);
                }
            }
            // coins from mobs, not from menus or trades
            else if (working() && mc.gui.screen() == null && change < 1_000_000) each(s -> s.coins += change);
        }
        lastPurse = purse;
        Map<String, Integer> gained = gains.inventory(mc);
        xp.tab(Place.tab, !working() || paused);
        stash.tick(working() && !paused);
        if (!working() || paused) return;
        active += elapsed;
        gained.forEach((id, n) -> each(s -> s.items.merge(id, (long) n, Long::sum)));
        each(s -> s.activeMs += elapsed);
        if (running && bossAt == 0) spawnMs += elapsed;
    }

    /** Called when your boss is first seen and while it's alive. */
    private void fight(double before, boolean fresh) {
        if (fresh || bossAt == 0) {
            bossAt = System.currentTimeMillis();
            bossDamage = ownFight = topHit = 0;
            long took = spawnMs;
            if (running && sawStart && took > 0) each(s -> { s.spawns++; s.spawnMs += took; });
        } else if (before > health) bossDamage += before - health;
    }

    @Override
    public void chat(Component message, boolean overlay) {
        if (overlay) { xp.bar(Stacks.clean(message.getString()), !working() || paused); return; }
        String text = Stacks.clean(message.getString());
        if (text.startsWith("SLAYER QUEST FAILED")) end(false);
        else if (text.startsWith("NICE! SLAYER BOSS SLAIN") || text.startsWith("SLAYER QUEST COMPLETE")) end(true);
        if (working() && !paused) Shards.read(text).forEach((id, n) -> each(s -> s.items.merge(id, (long) n, Long::sum)));
        if (working() && !paused) Gains.sacks(message).forEach((id, n) -> each(s -> s.items.merge(id, (long) n, Long::sum)));
    }

    private static double items(Config.SlayerStat s) { return s.items.entrySet().stream().mapToDouble(e -> Market.worth(e.getKey()) * e.getValue()).sum(); }
    private static double profit(Config.SlayerStat s) { return items(s) + s.coins - s.cost; }
    private static double perHour(Config.SlayerStat s) { return s.activeMs < 60_000 ? 0 : profit(s) / (s.activeMs / 3_600_000.0); }
    private static String average(long ms, int n) { return n == 0 ? "-" : Fmt.time(ms / n).replaceFirst("^0:", ""); }

    /** Coins per hour for each boss you've fought, best first. */
    public static List<Rates.Spot> ranking() {
        return Config.INSTANCE.progress.slayers.entrySet().stream().filter(e -> e.getValue().activeMs >= 300_000)
                .map(e -> new Rates.Spot(e.getKey(), perHour(e.getValue()), e.getValue().activeMs))
                .sorted(Comparator.comparingDouble(Rates.Spot::perHour).reversed()).toList();
    }

    /** Called every frame (or every tick as a backup): a line from your crosshair to each beacon and head. */
    private void drawLines(Minecraft mc, float partial) {
        if (boss == null || mc.player == null || Config.INSTANCE.disabled.contains(id())) return;
        if (Config.INSTANCE.slayerBoxes) {
            // a second, slightly bigger box makes it thick enough to see from across the arena
            for (BlockPos p : beacons.keySet()) for (double d : new double[] {0, 0.06})
                Draw.box(p.getX() - d, p.getY() - d, p.getZ() - d, p.getX() + 1 + d, p.getY() + 1 + d, p.getZ() + 1 + d, Ui.RED);
            for (BlockPos p : beacons.keySet()) Gizmos.billboardTextOverBlock("BEACON", p, 1, Ui.RED, 0.6f).setAlwaysOnTop();
            if (thrown != null) head(thrown, partial, 0.45, Ui.GOLD);
            for (ArmorStand s : sacs) head(s, partial, 0.55, Ui.GREEN);
        }
        if (!Config.INSTANCE.slayerLines) return;
        Vec3 from = mc.player.getEyePosition(partial).add(mc.player.getViewVector(partial).scale(2));
        for (BlockPos p : beacons.keySet()) line(from, new Vec3(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5), Ui.RED);
        if (thrown != null) line(from, thrown.getPosition(partial).add(0, 1.7, 0), Ui.GOLD);
        for (ArmorStand s : sacs) line(from, s.getPosition(partial).add(0, 1.7, 0), Ui.GREEN);
        for (ArmorStand h : heads) line(from, h.getPosition(partial).add(0, 1.7, 0), Ui.BLUE);
    }

    /** A box around what an armor stand wears. */
    private static void head(ArmorStand s, float partial, double half, int color) {
        Vec3 at = s.getPosition(partial).add(0, 1.7, 0);
        Draw.box(at.x - half, at.y - half, at.z - half, at.x + half, at.y + half, at.z + half, color);
    }

    /**
     * Egg sacs hang in the air over the Tarantula Broodfather while it heals at two thirds and one third of its health.
     * Either their name says so, or they're heads floating above it that belong to nobody.
     */
    private void readSacs(Minecraft mc, Entity tag, List<ArmorStand> stands, List<Entity> named) {
        sacs.clear();
        if (!boss.contains("Tarantula") && !boss.contains("Conjoined")) return;
        boolean webs = maxHealth > 0 && health / maxHealth < 0.72;
        for (ArmorStand s : stands) {
            if (s.distanceTo(tag) > 20) continue;
            boolean says = s.getCustomName() != null && text(s).matches("(?i).*\\b(egg|sac)s?\\b.*");
            boolean floats = webs && s.getItemBySlot(EquipmentSlot.HEAD).getItem() == Items.PLAYER_HEAD && s.getVehicle() == null
                    // the name tag is over its head, so this is well above the boss itself
                    && s.getY() > tag.getY() - 0.5 && !owned(mc, s, named);
            if (says || floats) sacs.add(s);
        }
        // the name and the head can be two armor stands in the same place
        for (ArmorStand s : List.copyOf(sacs))
            if (s.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && sacs.stream().anyMatch(o -> o != s && o.distanceTo(s) < 1.5 && !o.getItemBySlot(EquipmentSlot.HEAD).isEmpty())) sacs.remove(s);
    }

    /** Pets float around too. They have a level in their name and stay close to a player. */
    private static boolean owned(Minecraft mc, ArmorStand s, List<Entity> named) {
        for (Entity n : named) if (n.distanceTo(s) < 2.5 && text(n).contains("[Lv")) return true;
        for (Entity p : mc.level.players()) if (p.distanceTo(s) < 3) return true;
        return false;
    }

    private static void line(Vec3 from, Vec3 to, int color) { Gizmos.line(from, to, color, 4).setAlwaysOnTop(); }

    @Override
    public void init() {
        net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (boss != null && player == Minecraft.getInstance().player)
                for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) if (e.getId() == bossId && flat(e, entity) < 4) attackedAt = System.currentTimeMillis();
            return net.minecraft.world.InteractionResult.PASS;
        });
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
            ui.toggle("Boxes around beacons and egg sacs", c.slayerBoxes, () -> c.slayerBoxes = !c.slayerBoxes);
            ui.note("Red lines go to beacons on the ground, gold to one still in the air, blue to heads, green to the Broodfather's egg sacs. They show through walls.");
            ui.toggle("Boss bar at the top of the screen", c.slayerBar, () -> c.slayerBar = !c.slayerBar);
            ui.slider("How far down the boss bar sits", c.slayerBarDown, v -> c.slayerBarDown = v);
            ui.toggle("Show in dungeons", c.slayerInDungeons, () -> c.slayerInDungeons = !c.slayerInDungeons);
            ui.header("Lifetime");
            if (c.progress.slayers.isEmpty()) ui.note("Finish a quest to see it here.");
            c.progress.slayers.entrySet().stream().sorted((a, b) -> Double.compare(perHour(b.getValue()), perHour(a.getValue()))).forEach(e -> {
                var s = e.getValue();
                ui.card(e.getKey(), Fmt.num(perHour(s)) + "/h", s.kills + " killed" + (s.fails > 0 ? ", " + s.fails + " failed" : "")
                        + ". Spawn " + average(s.spawnMs, s.spawns) + ", kill " + average(s.killMs, s.kills)
                        + (s.bestMs > 0 ? ", best " + seconds(s.bestMs) : "") + (killsPerHour(s) > 0 ? ", about " + Fmt.num(killsPerHour(s)) + " kills an hour" : "")
                        + (s.ownMs > 0 && s.ownDamage > 0 ? ", " + Fmt.num(s.ownDamage / (s.ownMs / 1000.0)) + " DPS" : "")
                        + (s.ownHits > 0 ? ", " + Fmt.num(s.ownHitDamage / s.ownHits) + " per hit" : "") + ". Profit " + Fmt.num(profit(s))
                        + " = drops " + Fmt.num(items(s)) + " + coins " + Fmt.num(s.coins) + " - quests " + Fmt.num(s.cost) + ".",
                        profit(s) >= 0 ? Ui.GREEN : Ui.RED, -1);
            });
            ui.note("DPS and damage per hit count the numbers that pop up right after you attack. Vampire quests are paid in motes, which aren't counted.");
            ui.header("Right now");
            ui.line("Quest", quest == null ? "none seen" : quest + " " + progress, Ui.WHITE);
            ui.line("Boss", boss == null ? "none seen" : boss, Ui.WHITE);
            ui.note("If your boss is next to you and not seen here, run /se slayer debug beside it and send what it copies with your bug report.");
        }));
    }

    private void clear() {
        boss = null; bossId = -1; laser = -1; thrown = null;
        beacons.clear(); heads.clear(); sacs.clear(); headCache.clear();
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
        // damage numbers that pop up around the boss
        List<Double> crits = new ArrayList<>(), plain = new ArrayList<>();
        for (Entity s : named) {
            if (s.distanceTo(tag) > 5) continue;
            Matcher d = SPLASH.matcher(text(s));
            if (!d.find() || !splashes.add(s.getId())) continue;
            (CRIT.matcher(text(s)).find() ? crits : plain).add(amount(d.group(1)));
        }
        aiming(Minecraft.getInstance(), tag);
        hits(crits, plain);
        if (splashes.size() > 5000) splashes.clear();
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

    private static Config c() { return Config.INSTANCE; }

    /** Health, or hits left during a hits phase, across the top of the screen. */
    @Override
    public void hud(net.minecraft.client.gui.GuiGraphicsExtractor g, Minecraft mc) {
        if (!c().slayerBar || boss == null || hits <= 0 && maxHealth <= 0) return;
        boolean phase = hits > 0;
        float left = Math.clamp(phase ? hits / (float) Math.max(1, maxHits) : (float) (health / maxHealth), 0f, 1f);
        // the same bar the Wither has
        int w = 182, x = (g.guiWidth() - w) / 2, y = 12 + (g.guiHeight() - 40) * c().slayerBarDown / 100;
        String color = phase ? "purple" : left > 0.5 ? "green" : left > 0.2 ? "yellow" : "red";
        String text = boss + "  §f" + (phase ? hits + " hits" : Fmt.num(health) + "§c❤");
        g.text(mc.font, text, (g.guiWidth() - mc.font.width(text)) / 2, y - 9, Ui.PURPLE, true);
        sprite(g, color + "_background", x, y, w);
        sprite(g, "notched_10_background", x, y, w);
        g.enableScissor(x, y, x + Math.round(w * left), y + 5);
        sprite(g, color + "_progress", x, y, w);
        sprite(g, "notched_10_progress", x, y, w);
        g.disableScissor();
    }

    private static void sprite(net.minecraft.client.gui.GuiGraphicsExtractor g, String name, int x, int y, int w) {
        g.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, net.minecraft.resources.Identifier.withDefaultNamespace("boss_bar/" + name), x, y, w, 5);
    }

    @Override public String trackerTitle() { return boss != null ? boss : quest != null ? quest : "Slayer"; }
    @Override public String headerText() { return clock; }
    @Override public int accent() { return Ui.PURPLE; }
    @Override public Config.HudPos hudPos() { return Config.INSTANCE.slayerHud; }
    @Override public boolean showing() { return working(); }
    @Override public long workedAt() { return boss != null ? System.currentTimeMillis() : workedAt; }
    @Override public boolean recent() { return working() || paused; }
    @Override public boolean paused() { return paused; }
    @Override public void togglePause() { paused = !paused; }
    @Override public void resetTracker() { session.clear(); xp.reset(); stash.reset(); active = 0; }
    @Override public void newLobby() { resetTracker(); paused = false; }

    @Override
    public List<Row> rows() {
        if (boss == null && quest == null) return List.of(Row.bar("Laser", "5.2s", Ui.RED, 0.6f),
                Row.value("Beacon 3.1s", "↖ 6m", Ui.BLUE), Row.section("SESSION", "", "AVERAGE"), Row.value("Spawn time", "1:12", Ui.WHITE),
                Row.value("Kill time", "0:24", Ui.WHITE), Row.stat("Profit", "3.2M", "9.6M/h", Ui.GOLD));
        List<Row> rows = new ArrayList<>();
        if (boss == null) rows.add(done >= 0 ? Row.bar("To spawn", progress, Ui.GREEN, done) : Row.value("Quest", progress.isEmpty() ? "started" : progress, Ui.GREEN));
        else if (boss.contains("Bloodfiend") && maxHealth > 0 && health / maxHealth <= 0.2) rows.add(Row.value("STEAK STAKE", "NOW", Ui.RED));
        if (boss != null && laser > 0) rows.add(Row.bar("Laser", String.format("%.1fs", laser), Ui.RED, (float) (laser / LASER_SECONDS)));
        if (!shield.isEmpty()) rows.add(Row.value("Attunement", shield, Ui.GOLD));
        if (!cue.isEmpty()) rows.add(Row.value("Attack", cue, Ui.RED));
        if (thrown != null) rows.add(Row.value("Beacon in the air", Nav.to(thrown.getX(), thrown.getY() + 1.7, thrown.getZ()), Ui.GOLD));
        beacons.forEach((p, since) -> rows.add(Row.value(
                String.format("Beacon %.1fs", Math.max(0, BEACON_SECONDS - (System.currentTimeMillis() - since) / 1000.0)),
                Nav.to(p.getX() + 0.5, p.getY(), p.getZ() + 0.5), Ui.RED)));
        for (ArmorStand h : heads.subList(0, Math.min(3, heads.size()))) rows.add(Row.value("Head", Nav.to(h.getX(), h.getY() + 1.7, h.getZ()), Ui.BLUE));
        if (heads.size() > 3) rows.add(Row.value("More heads", String.valueOf(heads.size() - 3), Ui.BLUE));
        var stat = session.get(quest != null ? quest : boss);
        if (stat == null) return rows;
        rows.add(Row.line());
        rows.add(Row.section("SESSION", "TOTAL", "AVERAGE"));
        rows.add(Row.stat("Bosses", String.valueOf(stat.kills), stat.fails > 0 ? stat.fails + " failed" : "", Ui.WHITE));
        rows.add(Row.stat("Spawn time", "", average(stat.spawnMs, stat.spawns), Ui.WHITE));
        rows.add(Row.stat("Kill time", "", average(stat.killMs, stat.kills), Ui.WHITE));
        rows.add(Row.stat("Best kill", "", stat.bestMs == 0 ? "-" : seconds(stat.bestMs), Ui.PURPLE));
        rows.add(Row.stat("Kills per hour", "", killsPerHour(stat) == 0 ? "-" : Fmt.num(killsPerHour(stat)), Ui.WHITE));
        rows.add(Row.stat("Your DPS", "", stat.ownMs == 0 ? "-" : Fmt.num(stat.ownDamage / (stat.ownMs / 1000.0)), Ui.RED));
        rows.add(Row.stat("Your damage per hit", "", stat.ownHits == 0 ? "-" : Fmt.num(stat.ownHitDamage / stat.ownHits), Ui.RED));
        rows.add(Row.stat("Quest cost", "-" + Fmt.num(stat.cost), stat.started == 0 ? "-" : "-" + Fmt.num(stat.cost / stat.started), Ui.RED));
        rows.add(Row.stat("Profit", Fmt.num(profit(stat) + stash.value(stat.items, Market::worth)), Fmt.num(perHour(stat)) + "/h", Ui.GOLD));
        xp.rows(rows, active);
        if (stash.gained() > 0) rows.add(Row.stat("In your stash, about", Fmt.num(stash.gained()), Fmt.num(stash.value(stat.items, Market::worth)), Ui.GOLD));
        return rows;
    }
}
