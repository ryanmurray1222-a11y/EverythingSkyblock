package dev.everythingsb.core;

import dev.everythingsb.util.Config;
import java.util.List;

/** A HUD tracker. Core draws it, moves it and handles clicks in the inventory. */
public interface Tracker {
    /**
     * A line on a panel. mid and right are the two columns (null if unused), bar is 0..1 or negative for none.
     * If remove is set, clicking the line runs it.
     */
    record Row(Kind kind, String text, String mid, String right, int color, int valueColor, float bar, Runnable remove, Paint paint) {
        public enum Kind { TEXT, SECTION, LINE, TIP, CANVAS }
        /** Draws a picture at 0,0. */
        public interface Paint { void draw(net.minecraft.client.gui.GuiGraphicsExtractor g, net.minecraft.client.gui.Font font); }

        public Row(Kind kind, String text, String mid, String right, int color, int valueColor, float bar, Runnable remove) {
            this(kind, text, mid, right, color, valueColor, bar, remove, null);
        }
        /** A picture of this size between the other lines. */
        public static Row canvas(int width, int height, Paint paint) { return new Row(Kind.CANVAS, "", null, null, height, width, -1, null, paint); }

        public Row(String text) { this(text, null); }
        public Row(String text, Runnable remove) { this(Kind.TEXT, text, null, null, Ui.LABEL, Ui.WHITE, -1, remove); }

        public static Row section(String title, String mid, String right) {
            return new Row(Kind.SECTION, title, mid, right, 0, Ui.DIM, -1, null);
        }
        public static Row line() { return new Row(Kind.LINE, "", null, null, 0, 0, -1, null); }
        public static Row tip(String text) { return new Row(Kind.TIP, text, null, null, Ui.LABEL, 0, -1, null); }
        /** Label with a total and a per hour column. */
        public static Row stat(String label, String total, String perHour, int valueColor) {
            return new Row(Kind.TEXT, label, total, perHour, Ui.LABEL, valueColor, -1, null);
        }
        public static Row value(String label, String value, int valueColor) { return stat(label, null, value, valueColor); }
        public static Row bar(String label, String value, int color, float bar) {
            return new Row(Kind.TEXT, label, null, value, Ui.WHITE, color, Math.clamp(bar, 0f, 1f), null);
        }
        public Row onClick(Runnable action) { return new Row(kind, text, mid, right, color, valueColor, bar, action, paint); }
    }

    /** Most item lines shown at once. Everything is still counted. */
    int MAX_ITEMS = 10;

    String trackerTitle();
    Config.HudPos hudPos();
    /** Should it be on screen while playing? */
    boolean showing();
    /** Should it be offered in the inventory? */
    boolean recent();
    boolean paused();
    void togglePause();
    void resetTracker();
    List<Row> rows();
    /** False for things like maps, which may be on screen together with a tracker. */
    default boolean activity() { return true; }
    /** When you last really did what this tracks, not just held the tool for it. */
    default long workedAt() { return showing() ? System.currentTimeMillis() : 0; }
    /** Should it be on the screen for moving trackers? */
    default boolean editable() { return true; }
    /** Right side of the title bar, usually the session time. */
    default String headerText() { return ""; }
    default int accent() { return Ui.ACCENT; }
    /** You changed server or warped: stay hidden until something new is tracked. */
    default void warped() {}
    /** You joined another lobby or came back to SkyBlock: every session starts over. */
    default void newLobby() { resetTracker(); }
}
