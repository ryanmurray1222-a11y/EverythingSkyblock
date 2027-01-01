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

    public static void say(String text) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.sendSystemMessage(Component.literal("§3[SE] §7" + text));
    }
}
