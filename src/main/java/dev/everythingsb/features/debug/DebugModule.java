package dev.everythingsb.features.debug;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.item.ItemStack;
import java.util.*;

/** /se debug menu copies the menus you opened last, so they can be pasted into a bug report. */
public class DebugModule implements Module {
    private static final int KEEP = 8;
    /** Title -> items by slot, oldest first. */
    private final Map<String, List<ItemStack>> menus = new LinkedHashMap<>();
    private int ticks;

    @Override public String id() { return "debug"; }
    @Override public String name() { return "Debug"; }
    @Override public boolean canDisable() { return false; }

    @Override
    public void init() {
        // doesn't use Containers, so it still works if that part is what's broken
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof AbstractContainerScreen<?> container) || screen instanceof InventoryScreen) return;
            ScreenEvents.afterTick(screen).register(s -> {
                if (++ticks % 5 != 0) return;
                var slots = container.getMenu().slots;
                List<ItemStack> items = new ArrayList<>();
                for (int i = 0; i < slots.size() - 36; i++) items.add(slots.get(i).getItem());
                if (items.stream().allMatch(ItemStack::isEmpty)) return;
                String title = Stacks.clean(s.getTitle().getString());
                menus.remove(title);
                menus.put(title, items);
                while (menus.size() > KEEP) menus.remove(menus.keySet().iterator().next());
            });
        });
    }

    private static String write(String title, List<ItemStack> items) {
        StringBuilder out = new StringBuilder("=== MENU \"" + title + "\" " + items.size() + " slots\n");
        Map<String, List<Integer>> same = new LinkedHashMap<>();
        for (int i = 0; i < items.size(); i++) {
            ItemStack s = items.get(i);
            if (s.isEmpty() || Stacks.name(s).isEmpty()) continue;
            String id = Stacks.id(s);
            same.computeIfAbsent(s.getCount() + "x " + Stacks.name(s) + " [" + s.getItem() + (id.isEmpty() ? "" : ", " + id) + "] "
                    + String.join(" | ", Stacks.lore(s)), k -> new ArrayList<>()).add(i);
        }
        same.forEach((text, at) -> out.append(at).append(" ").append(text).append("\n"));
        return out.toString();
    }

    private int copy(String text, String what) {
        Minecraft.getInstance().keyboardHandler.setClipboard(text);
        Commands.say("Copied " + what + ". Paste it where you report the problem.");
        return 1;
    }

    private int menus(boolean all) {
        if (menus.isEmpty()) { Commands.say("Open a menu first, close it, then run this again."); return 1; }
        StringBuilder out = new StringBuilder("version 6.1.2, profile \"" + Config.INSTANCE.profile + "\", auctions: " + binscout.AuctionData.status() + ", last sign: " + dev.everythingsb.features.ah.SearchSign.last + "\nclicks and commands:\n" + String.join("\n", Containers.LOG) + "\n");
        String last = "";
        for (String title : menus.keySet()) last = title;
        if (all) menus.forEach((title, items) -> out.append(write(title, items)));
        else out.append(write(last, menus.get(last)));
        return copy(out.toString(), all ? "the last " + menus.size() + " menus" : "the menu " + last);
    }

    private int screen() {
        Minecraft mc = Minecraft.getInstance();
        StringBuilder out = new StringBuilder("=== TAB LIST\n");
        if (mc.getConnection() != null) for (var p : mc.getConnection().getListedOnlinePlayers())
            if (p.getTabListDisplayName() != null) out.append(Stacks.clean(p.getTabListDisplayName().getString())).append("\n");
        out.append("=== SCOREBOARD\n");
        var board = mc.level.getScoreboard();
        for (var holder : board.getTrackedPlayers()) {
            var team = board.getPlayersTeam(holder.getScoreboardName());
            if (team != null) out.append(Stacks.clean(team.getPlayerPrefix().getString() + team.getPlayerSuffix().getString())).append("\n");
        }
        return copy(out.toString(), "the tab list and scoreboard (player names included)");
    }

    @Override
    public void commands(LiteralArgumentBuilder<FabricClientCommandSource> node) {
        node.executes(c -> menus(false))
            .then(ClientCommands.literal("menu").executes(c -> menus(false)))
            .then(ClientCommands.literal("menus").executes(c -> menus(true)))
            .then(ClientCommands.literal("tab").executes(c -> screen()));
    }
}
