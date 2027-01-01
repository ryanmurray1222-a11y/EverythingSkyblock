package dev.everythingsb.features.chat;

import dev.everythingsb.core.Module;
import dev.everythingsb.util.*;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import dev.everythingsb.core.Panel;
import dev.everythingsb.core.Ui;

/** Shift click a chat message to copy it. Normal clicks are left to the game. */
public class ChatCopy implements Module {
    private static long copiedAt;
    private static double copiedX, copiedY;

    @Override public String id() { return "chatcopy"; }
    @Override public String name() { return "Shift Click to Copy Chat"; }

    @Override
    public void init() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof ChatScreen)) return;
            ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
                if (event.button() > 1 || !mc.hasShiftDown() || Config.INSTANCE.disabled.contains(id())) return true;
                String text = ChatLines.at(event.x(), event.y(), s.height);
                if (text == null || text.isBlank()) {
                    if (!ChatLines.problem.isEmpty() && !ChatLines.problem.startsWith("no message")) Commands.say("Couldn't copy that: " + ChatLines.problem);
                    return true;
                }
                mc.keyboardHandler.setClipboard(text.replaceAll("§.", "").strip());
                copiedAt = System.currentTimeMillis();
                copiedX = event.x();
                copiedY = event.y();
                return false;
            });
            // a note by the mouse, because a chat message would move the chat
            ScreenEvents.afterExtract(screen).register((s, g, mouseX, mouseY, delta) -> {
                if (System.currentTimeMillis() - copiedAt < 900) note(g, mc.font);
            });
        });
    }

    private static void note(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font) {
        Panel.button(g, font, "Copied", (int) copiedX + 8, (int) copiedY - 16, font.width("Copied") + 10, 13, Ui.GREEN, false);
    }
}
