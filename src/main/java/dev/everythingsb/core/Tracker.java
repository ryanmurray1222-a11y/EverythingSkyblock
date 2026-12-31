package dev.everythingsb.core;

import dev.everythingsb.util.Config;
import java.util.List;

/** A HUD tracker. Core draws it, moves it and handles clicks in the inventory. */
public interface Tracker {
    /** A line of text. If remove is set, clicking the line in the inventory runs it. */
    record Row(String text, Runnable remove) {
        public Row(String text) { this(text, null); }
    }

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
}
