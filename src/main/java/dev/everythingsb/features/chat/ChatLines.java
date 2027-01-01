package dev.everythingsb.features.chat;

/** Filled in by ChatComponentMixin: finds which chat message is under the mouse. */
public interface ChatLines {
    final class Holder {
        public static ChatLines current;
    }

    /** The whole message at this screen position, or null. */
    String everythingsb$messageAt(double x, double y, int screenHeight);
}
