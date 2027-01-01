package dev.everythingsb.util;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;

public final class Commands {
    /** Sends a command straight to Hypixel, so this mod's own shortcuts can't catch it again. No slash. */
    public static int send(String command) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection != null) connection.send(new ServerboundChatCommandPacket(command));
        return 1;
    }

    private static long sentAt;

    /** Sends a command that opens a menu or warps, with the current menu left open: Hypixel replaces it by itself. No slash. */
    public static void open(String command) {
        var player = Minecraft.getInstance().player;
        // Hypixel ignores commands that come too fast after each other
        if (player == null || System.currentTimeMillis() - sentAt < 250) return;
        sentAt = System.currentTimeMillis();
        dev.everythingsb.core.Containers.note("sent /" + command);
        player.connection.sendCommand(command);
    }

    private static String queued;
    private static int wait;

    /** Closes the open menu, then sends the command a moment later so the server has closed it too. No slash. */
    public static void leave(String command) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        player.closeContainer();
        queued = command;
        wait = 3;
    }

    /** Every tick. */
    public static void tick() {
        if (queued == null || --wait > 0) return;
        String command = queued;
        queued = null;
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        dev.everythingsb.core.Containers.note("sent /" + command);
        // the same way the game sends what you type in chat
        player.connection.sendCommand(command);
    }

    /** Opens this item on the bazaar, or on the auction house if it isn't sold there. */
    public static void find(String id) {
        String name = Market.name(id);
        // the bazaar search wants enchanted books without their level
        if (bazaarhelper.BazaarData.product(id) != null) leave("bz " + (id.startsWith("ENCHANTMENT_") ? name.replaceAll(" (\\d+|[IVX]+)$", "") : name));
        else leave("ahs " + name);
    }

    public static void say(String text) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.sendSystemMessage(Component.literal("§3[SE] §7" + text));
    }
}
