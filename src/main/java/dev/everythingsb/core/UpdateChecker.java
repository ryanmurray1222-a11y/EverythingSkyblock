package dev.everythingsb.core;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.net.URI;
import java.net.http.*;
import java.util.Properties;
import java.util.regex.Pattern;

/** Compares this jar's version with the version in your GitHub repository's build.gradle. */
public final class UpdateChecker {
    private static String repo = "", version = "0";
    private static volatile String newer;
    private static boolean shown;

    public static void check() {
        try (var in = UpdateChecker.class.getResourceAsStream("/update.properties")) {
            Properties p = new Properties();
            p.load(in);
            repo = p.getProperty("repo", "");
            version = p.getProperty("version", "0");
        } catch (Exception e) {
            return;
        }
        if (repo.isEmpty()) return;
        var request = HttpRequest.newBuilder(URI.create("https://raw.githubusercontent.com/" + repo + "/main/build.gradle")).build();
        HttpClient.newHttpClient().sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenAccept(r -> {
            var m = Pattern.compile("(?m)^version = '([0-9.]+)'").matcher(r.body());
            if (r.statusCode() == 200 && m.find() && isNewer(m.group(1), version)) newer = m.group(1);
        });
    }

    private static boolean isNewer(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int l = i < x.length ? Integer.parseInt(x[i]) : 0, r = i < y.length ? Integer.parseInt(y[i]) : 0;
            if (l != r) return l > r;
        }
        return false;
    }

    /** Pops up once per launch, after you've joined and no other screen is open. */
    public static void tick(Minecraft mc) {
        if (shown || newer == null || mc.player == null || mc.gui.screen() != null) return;
        shown = true;
        mc.gui.setScreen(new Popup("https://github.com/" + repo + "/actions", newer));
    }

    private static class Popup extends Screen {
        private final String url, latest;

        Popup(String url, String latest) {
            super(Component.literal("Update available"));
            this.url = url;
            this.latest = latest;
        }

        @Override
        protected void init() {
            addRenderableWidget(Button.builder(Component.literal("Copy download link"),
                    b -> minecraft.keyboardHandler.setClipboard(url)).bounds(width / 2 - 100, height / 2 + 10, 200, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Later"),
                    b -> onClose()).bounds(width / 2 - 100, height / 2 + 34, 200, 20).build());
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            super.extractRenderState(g, mouseX, mouseY, delta);
            String text = "Everything Skyblock " + latest + " is out (you have " + version + ")";
            g.text(font, text, width / 2 - font.width(text) / 2, height / 2 - 14, Ui.ACCENT, true);
        }
    }
}
