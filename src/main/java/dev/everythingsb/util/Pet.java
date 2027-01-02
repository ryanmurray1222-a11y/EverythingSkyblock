package dev.everythingsb.util;


import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the Pet tab widget and estimates time to level 100. */
public final class Pet {
    private final String key;
    private final java.util.function.LongSupplier activeMs;
    private ItemStack hovered = ItemStack.EMPTY;
    private List<String> lore = List.of();
    private long hoveredAt;

    public Pet(String key, java.util.function.LongSupplier activeMs) {
        this.key = key;
        this.activeMs = activeMs;
    }

    public String target() { return Config.INSTANCE.petTargets.getOrDefault(key, ""); }

    public void clearTarget() {
        Config.INSTANCE.petTargets.remove(key);
        Config.INSTANCE.petLevels.remove(key);
    }

    /** Hover a pet in the Pets menu and press the key to track it. */
    public void registerPicker(net.minecraft.client.KeyMapping mapping) {
        ItemTooltipCallback.EVENT.register((stack, context, type, lines) -> {
            hovered = stack;
            lore = lines.stream().map(l -> l.getString().replaceAll("§.", "")).toList();
            hoveredAt = System.currentTimeMillis();
        });
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!screen.getTitle().getString().contains("Pets")) return;
            ScreenKeyboardEvents.afterKeyPress(screen).register((sc, event) -> {
                if (!mapping.matches(event) || System.currentTimeMillis() - hoveredAt > 500) return;
                if (select(hovered.getHoverName().getString().replaceAll("§.", ""), lore))
                    mc.player.sendSystemMessage(Component.literal("[SE] " + key + " now tracks " + target()));
            });
        });
    }

    static final int[] XP = {100,110,120,130,145,160,175,190,210,230,250,275,300,330,360,400,440,490,540,600,660,730,800,880,960,1050,1150,1260,1380,1510,1650,1800,1960,2130,2310,2500,2700,2920,3160,3420,3700,4000,4350,4750,5200,5700,6300,7000,7800,8700,9700,10800,12000,13300,14700,16200,17800,19500,21300,23200,25200,27400,29800,32400,35200,38200,41400,44800,48400,52200,56200,60400,64800,69400,74200,79200,84700,90700,97200,104200,111700,119700,128200,137200,146700,156700,167700,179700,192700,206700,221700,237700,254700,272700,291700,311700,333700,357700,383700,411700,441700,476700,516700,561700,611700,666700,726700,791700,861700,936700,1016700,1101700,1191700,1286700,1386700,1496700,1616700,1746700,1886700};
    private static final int[] OFFSETS = {0, 6, 11, 16, 20}; // common .. legendary/mythic
    private static final Pattern NAME = Pattern.compile("\\[Lvl (\\d+)]\\s*(.+)");
    private static final Pattern PROGRESS = Pattern.compile("([\\d,.]+[kKmM]?)\\s*/\\s*([\\d,.]+[kKmM]?)(?:\\s*XP)?");

    public String name;
    public int level;
    double remaining = -1;
    private double lastTotal = -1, gained;
    private boolean matching;
    private long since;

    /** Reads a "[Lvl N] Name" line. Ignores every pet except the chosen one. */
    public void line(String line) {
        Matcher n = NAME.matcher(line);
        if (!n.find()) return;
        String found = clean(n.group(2));
        String target = target();
        int lvl = Integer.parseInt(n.group(1));
        int chosen = Config.INSTANCE.petLevels.getOrDefault(key, 0);
        // same-named pets differ by level: only follow one at, or just above, the chosen level
        matching = target.isEmpty() || (found.equals(target) && (chosen == 0 || (lvl >= chosen && lvl <= chosen + 3)));
        if (!matching) return;
        if (!target.isEmpty() && lvl != chosen) { Config.INSTANCE.petLevels.put(key, lvl); Config.INSTANCE.save(); }
        if (!found.equals(name)) { name = found; lastTotal = -1; remaining = -1; resetRate(); }
        level = lvl;
    }

    public static String clean(String s) { return s.replace("\u2726", "").trim(); }

    /** Called when a pet is picked in the pet menu. */
    public boolean select(String title, java.util.List<String> lore) {
        Matcher n = NAME.matcher(title);
        if (!n.find()) return false;
        Config.INSTANCE.petTargets.put(key, clean(n.group(2)));
        Config.INSTANCE.petLevels.put(key, Integer.parseInt(n.group(1)));
        Config.INSTANCE.save();
        name = null; lastTotal = -1; remaining = -1;
        line(title);
        for (String l : lore) progress(l);
        return true;
    }

    public void progress(String line) {
        Matcher m = PROGRESS.matcher(line);
        if (!matching || !m.find() || level < 1 || level >= 100) return;
        double have = number(m.group(1)), need = number(m.group(2));
        for (int off : OFFSETS) {
            if (Math.abs(XP[off + level - 1] - need) > need * 0.03) continue;
            double total = have, toMax = -have;
            for (int i = 0; i < level - 1; i++) total += XP[off + i];
            for (int i = level - 1; i < 99; i++) toMax += XP[off + i];
            if (lastTotal >= 0 && (total < lastTotal || total - lastTotal >= 2_000_000)) return;
            if (lastTotal >= 0) gained += total - lastTotal;
            lastTotal = total;
            remaining = toMax;
            return;
        }
    }

    public void resetRate() { gained = 0; since = activeMs.getAsLong(); }

    public String eta() {
        double hours = (activeMs.getAsLong() - since) / 3_600_000.0;
        if (name == null) return target().isEmpty() ? "enable Pet tab widget" : "waiting for " + target();
        if (level >= 100) return "level " + level;
        if (remaining < 0 || gained <= 0 || hours <= 0) return "measuring...";
        double h = remaining / (gained / hours);
        return (int) h + "h " + (int) (h * 60 % 60) + "m";
    }

    /** The line every tracker shows, unless there's nothing left to level. */
    public void row(List<dev.everythingsb.core.Tracker.Row> rows) {
        if (name != null && level >= 100) return;
        rows.add(dev.everythingsb.core.Tracker.Row.value((name == null ? "Pet" : name) + " to 100", eta(), dev.everythingsb.core.Ui.GREEN));
    }

    public static double number(String s) {
        s = s.replace(",", "");
        char c = Character.toLowerCase(s.charAt(s.length() - 1));
        double mult = c == 'k' ? 1e3 : c == 'm' ? 1e6 : c == 'b' ? 1e9 : 1;
        return Double.parseDouble(mult == 1 ? s : s.substring(0, s.length() - 1)) * mult;
    }
}
