package dev.everythingsb.core;

import java.util.function.Consumer;

/** Lets any module open the menu on a given tab. */
public final class Menu {
    public static Consumer<String> opener;
    public static void open(String page) { opener.accept(page); }
}
