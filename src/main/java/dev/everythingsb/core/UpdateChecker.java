package dev.everythingsb.core;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import java.net.URI;
import java.net.http.*;
import java.util.ArrayList;
import java.util.List;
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
        private final List<Hud.Hit> hits = new ArrayList<>();

        Popup(String url, String latest) {
            super(Component.literal("Update available"));
            this.url = url;
            this.latest = latest;
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            super.extractRenderState(g, mouseX, mouseY, delta);
            hits.clear();
            var rows = List.of(Tracker.Row.value("New version", latest, Ui.GREEN), Tracker.Row.value("You have", version, Ui.WHITE),
                    Tracker.Row.line(),
                    Tracker.Row.value("Copy download link", ">", Ui.ACCENT).onClick(() -> minecraft.keyboardHandler.setClipboard(url)),
                    Tracker.Row.value("Later", ">", Ui.ACCENT).onClick(this::onClose));
            var spec = new Panel.Spec("EVERYTHING SKYBLOCK", "UPDATE", Ui.ACCENT, rows);
            int w = Panel.width(font, spec, false), h = Panel.height(font, spec, w, false);
            Hud.draw(g, font, spec, (width - w) / 2, (height - h) / 2, 1, mouseX, mouseY, hits, null);
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            return Hud.click(List.copyOf(hits), event.x(), event.y()) || super.mouseClicked(event, doubleClick);
        }
    }
}
