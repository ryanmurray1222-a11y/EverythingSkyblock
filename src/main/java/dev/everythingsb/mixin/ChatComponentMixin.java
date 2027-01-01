package dev.everythingsb.mixin;

import dev.everythingsb.features.chat.ChatLines;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;

/** Reads the chat lines on screen, for right click to copy. */
@Mixin(targets = "net.minecraft.client.gui.components.ChatComponent")
public abstract class ChatComponentMixin implements ChatLines {
    /** Gap between the newest line and the bottom of the screen. */
    private static final int everythingsb$BOTTOM = 40;

    @Shadow private List<GuiMessage.Line> trimmedMessages;
    @Shadow private int chatScrollbarPos;
    @Shadow public abstract double getScale();
    @Shadow public abstract int getLinesPerPage();
    @Shadow private int getLineHeight() { throw new AssertionError(); }
    @Shadow private int getWidth() { throw new AssertionError(); }

    @Inject(method = "tick()V", at = @At("HEAD"), require = 0)
    private void everythingsb$remember(CallbackInfo info) { ChatLines.Holder.current = this; }

    @Override
    public String everythingsb$messageAt(double x, double y, int screenHeight) {
        double scale = getScale(), fromBottom = Math.floor((screenHeight - everythingsb$BOTTOM) / scale) - y / scale;
        if (fromBottom < 0 || x < 0 || x / scale > getWidth() + 12) return null;
        int row = (int) (fromBottom / getLineHeight());
        int at = row + chatScrollbarPos;
        if (row >= getLinesPerPage() || at >= trimmedMessages.size()) return null;
        return trimmedMessages.get(at).parent().content().getString();
    }
}
