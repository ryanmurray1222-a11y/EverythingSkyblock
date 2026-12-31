package dev.everythingsb.solvers;

import dev.everythingsb.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Example solver: shows the answer to "QUICK MATHS! Solve: ..." only to you. It never types for you. */
public class QuickMathSolver implements Module {
    private static final Pattern QUESTION = Pattern.compile("^QUICK MATHS! Solve: ([0-9+\\-*/x() ]+)$");
    private String expr;
    private int pos;

    @Override public String id() { return "quickmath"; }
    @Override public String name() { return "Quick Math Solver"; }

    @Override
    public void chat(Component message, boolean overlay) {
        Matcher m = QUESTION.matcher(message.getString().replaceAll("§.", "").trim());
        var player = Minecraft.getInstance().player;
        if (overlay || player == null || !m.find()) return;
        expr = m.group(1).replace(" ", "").replace('x', '*');
        pos = 0;
        try {
            player.sendSystemMessage(Component.literal("[SE] Answer: " + sum()));
        } catch (RuntimeException e) {
            player.sendSystemMessage(Component.literal("[SE] Couldn't solve that one"));
        }
    }

    private long sum() {
        long v = product();
        while (peek('+') || peek('-')) v = expr.charAt(pos++) == '+' ? v + product() : v - product();
        return v;
    }

    private long product() {
        long v = value();
        while (peek('*') || peek('/')) v = expr.charAt(pos++) == '*' ? v * value() : v / value();
        return v;
    }

    private long value() {
        if (peek('(')) {
            pos++;
            long v = sum();
            pos++;
            return v;
        }
        int start = pos;
        if (peek('-')) pos++;
        while (pos < expr.length() && Character.isDigit(expr.charAt(pos))) pos++;
        return Long.parseLong(expr.substring(start, pos));
    }

    private boolean peek(char c) { return pos < expr.length() && expr.charAt(pos) == c; }
}
