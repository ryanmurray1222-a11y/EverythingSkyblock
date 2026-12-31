package dev.tidekit;

import dev.tidekit.core.*;
import dev.tidekit.core.Module;
import dev.tidekit.features.fishing.FishingTracker;
import dev.tidekit.features.minions.MinionModule;
import dev.tidekit.helpers.TimerHelper;
import dev.tidekit.solvers.QuickMathSolver;
import dev.tidekit.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import java.util.*;

public class Tidekit implements ClientModInitializer {
    /** Add new features to this list. */
    private final List<Module> modules = List.of(
            new FishingTracker(), new MinionModule(), new QuickMathSolver(), new TimerHelper());

    private boolean enabled(Module m) { return !Config.INSTANCE.disabled.contains(m.id()); }

    @Override
    public void onInitializeClient() {
        modules.forEach(Module::init);

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            Screens.tick(mc);
            if (mc.player == null || mc.level == null) return;
            Set<String> prices = new LinkedHashSet<>();
            for (Module m : modules) {
                if (!enabled(m)) continue;
                m.tick(mc);
                prices.addAll(m.priceIds());
            }
            Prices.tick(prices);
        });

        ClientReceiveMessageEvents.GAME.register((message, overlay) ->
                modules.stream().filter(this::enabled).forEach(m -> m.chat(message, overlay)));

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("tidekit", "hud"), (g, delta) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) modules.stream().filter(this::enabled).forEach(m -> m.hud(g, mc));
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> {
            var root = ClientCommands.literal("tk")
                    .executes(c -> { Screens.open(() -> new MainScreen(modules)); return 1; });
            for (Module m : modules) {
                var node = ClientCommands.literal(m.id());
                m.commands(node);
                root.then(node);
            }
            dispatcher.register(root);
        });

        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            modules.forEach(Module::shutdown);
            Config.INSTANCE.save();
        });
    }
}
