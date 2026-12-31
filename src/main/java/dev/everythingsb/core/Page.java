package dev.everythingsb.core;

import java.util.function.Consumer;

/** A tab in the /se menu. */
public record Page(String title, Consumer<Ui> content) {}
