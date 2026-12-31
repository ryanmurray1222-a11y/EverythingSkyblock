package dev.everythingsb;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.features.bazaar.BazaarModule;
import dev.everythingsb.features.fishing.FishingTracker;
import dev.everythingsb.features.foraging.ForagingTracker;
import dev.everythingsb.features.minions.MinionModule;
import dev.everythingsb.helpers.TimerHelper;
import dev.everythingsb.solvers.QuickMathSolver;
import dev.everythingsb.util.*;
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

public class EverythingSkyblock implements ClientModInitializer {
    /** Add new features to this list. */
    private final List<Module> modules = List.of(new FishingTracker(), new ForagingTracker(), new MinionModule(),
            new BazaarModule(),
            new QuickMathSolver(), new TimerHelper());

    private boolean enabled(Module m) { return !Config.INSTANCE.disabled.contains(m.id()); }

    private MenuScreen menu(String start) {
        Config c = Config.INSTANCE;
        List<Page> pages = new ArrayList<>();
        pages.add(new Page("General", ui -> {
            ui.header("Modules");
            for (Module m : modules)
                if (m.canDisable()) ui.toggle(m.name(), enabled(m), () -> { if (!c.disabled.remove(m.id())) c.disabled.add(m.id()); });
            ui.header("Display");
            ui.button("Price source", c.priceMode.name().replace('_', ' '),
                    () -> c.priceMode = Config.PriceMode.values()[(c.priceMode.ordinal() + 1) % 3]);
            ui.button("Move and resize trackers", ">", () -> Screens.open(HudEditScreen::new));
        }));
        modules.forEach(m -> pages.addAll(m.pages()));
        return new MenuScreen(pages, start);
    }

    @Override
    public void onInitializeClient() {
        modules.forEach(Module::init);
        Menu.opener = page -> Screens.open(() -> menu(page));
        UpdateChecker.check();

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            Screens.tick(mc);
            if (mc.player == null || mc.level == null) return;
            UpdateChecker.tick(mc);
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

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("everythingskyblock", "hud"), (g, delta) -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && !(mc.gui.screen() instanceof HudEditScreen))
                modules.stream().filter(this::enabled).forEach(m -> m.hud(g, mc));
        });

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> {
            for (String name : new String[] {"se", "everythingskyblock"}) {
                var root = ClientCommands.literal(name).executes(c -> { Menu.open("General"); return 1; });
                for (Module m : modules) {
                    var node = ClientCommands.literal(m.id());
                    m.commands(node);
                    root.then(node);
                }
                dispatcher.register(root);
            }
        });

        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            modules.forEach(Module::shutdown);
            Config.INSTANCE.save();
        });
    }
}
