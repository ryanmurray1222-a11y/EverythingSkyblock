package dev.everythingsb;

import dev.everythingsb.core.*;
import dev.everythingsb.core.Module;
import dev.everythingsb.features.ah.AccessoryModule;
import dev.everythingsb.features.ah.SearchModule;
import dev.everythingsb.features.ah.SearchScreen;
import dev.everythingsb.features.attributes.AttributeModule;
import dev.everythingsb.features.attributes.ShardPrices;
import dev.everythingsb.features.bazaar.BazaarModule;
import dev.everythingsb.features.bazaar.FilledOrders;
import dev.everythingsb.features.bits.BitsModule;
import dev.everythingsb.features.calc.CorpseLoot;
import dev.everythingsb.features.chat.ChatCopy;
import dev.everythingsb.features.commands.ShortcutModule;
import dev.everythingsb.features.containers.ContainerModule;
import dev.everythingsb.features.debug.DebugModule;
import dev.everythingsb.features.drops.DropModule;
import dev.everythingsb.features.essence.EssenceModule;
import dev.everythingsb.features.forge.ForgeModule;
import dev.everythingsb.features.dungeon.ChestModule;
import dev.everythingsb.features.dungeon.DungeonMap;
import dev.everythingsb.features.dungeon.DungeonModule;
import dev.everythingsb.features.calc.CouponModule;
import dev.everythingsb.features.chat.ChatCompact;
import dev.everythingsb.features.fishing.BaitModule;
import dev.everythingsb.features.inventory.EquipmentModule;
import dev.everythingsb.features.inventory.SlotNumbers;
import dev.everythingsb.features.hunting.HuntingModule;
import dev.everythingsb.features.kuudra.KuudraModule;
import dev.everythingsb.features.mining.CrystalMap;
import dev.everythingsb.features.visual.EtherwarpModule;
import dev.everythingsb.features.dungeon.TerminalModule;
import dev.everythingsb.features.inventory.ButtonsModule;
import dev.everythingsb.features.inventory.SlotLock;
import dev.everythingsb.features.money.MoneyModule;
import dev.everythingsb.features.recipes.RecipeModule;
import dev.everythingsb.features.recipes.RecipePin;
import dev.everythingsb.features.rift.RiftModule;
import dev.everythingsb.features.slayer.SlayerModule;
import dev.everythingsb.features.tree.TreeModule;
import dev.everythingsb.features.visual.ExtrasModule;
import dev.everythingsb.features.calc.CalculatorModule;
import dev.skyupgrade.client.UpgradeModule;
import io.github.miningcomms.MiningModule;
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
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import java.util.*;

public class EverythingSkyblock implements ClientModInitializer {
    private final MiningModule mining = new MiningModule();

    /** Add new features to this list. */
    private final List<Module> modules = List.of(new FishingTracker(), new ForagingTracker(), mining, mining.profit(),
            new CalculatorModule(mining::coinsPerHour), new UpgradeModule(), new MinionModule(), new BazaarModule(),
            new QuickMathSolver(), new TimerHelper(),
            new SearchModule(), new AttributeModule(), new RecipeModule(), new BitsModule(), new ContainerModule(),
            new DropModule(), new ShortcutModule(), new SlayerModule(), new RiftModule(), new ExtrasModule(),
            new AccessoryModule(), new CorpseLoot(), new FilledOrders(), new ChatCopy(), new DebugModule(),
            new EssenceModule(), new ForgeModule(), new TreeModule(), new ButtonsModule(), new MoneyModule(),
            new SlotLock(), new DungeonModule(), new ChestModule(), new TerminalModule(),
            new SlotNumbers(), new EquipmentModule(), new BaitModule(), new CouponModule(), new EtherwarpModule(), new CrystalMap(),
            new DungeonMap(), new ChatCompact(), new KuudraModule(), new HuntingModule(), new RecipePin(), new ShardPrices());

    private final List<Tracker> trackers = modules.stream()
            .filter(m -> m instanceof Tracker).map(m -> (Tracker) m).toList();

    private Object world;

    private int ticks;

    /** Gear, souls and corpse totals are kept for each SkyBlock profile. */
    private static void readProfile(Minecraft mc) {
        if (mc.getConnection() == null) return;
        for (var p : mc.getConnection().getListedOnlinePlayers()) {
            if (p.getTabListDisplayName() == null) continue;
            var m = PROFILE.matcher(Stacks.clean(p.getTabListDisplayName().getString()));
            if (m.find()) { Config.INSTANCE.useProfile(m.group(1) + "@" + mc.player.getName().getString()); return; }
        }
    }

    private static final java.util.regex.Pattern PROFILE = java.util.regex.Pattern.compile("^Profile: ([A-Za-z]+)"),
            PROFILE_CHAT = java.util.regex.Pattern.compile("^(?:You are playing on profile|Your profile was changed to): ([A-Za-z]+)");

    private void warped() { if (Config.INSTANCE.hideOnWarp) trackers.forEach(Tracker::warped); }

    private final Set<String> broken = new HashSet<>();

    /** One feature running into something unexpected shouldn't take the game down with it. */
    private void safely(Module m, Runnable what) {
        try { what.run(); }
        catch (RuntimeException e) {
            if (broken.add(m.id() + e.getClass())) { System.err.println("[everythingsb] " + m.id()); e.printStackTrace(); }
        }
    }

    private boolean enabled(Module m) { return !Config.INSTANCE.disabled.contains(m.id()); }

    private MenuScreen menu(String start) {
        Config c = Config.INSTANCE;
        List<Page> pages = new ArrayList<>();
        pages.add(new Page("General", ui -> {
            ui.header("Modules");
            for (Module m : modules)
                if (m.canDisable()) ui.toggle(m.name(), enabled(m), () -> { if (!c.disabled.remove(m.id())) c.disabled.add(m.id()); });
            ui.header("Display");
            ui.button("Price source", c.priceMode.label, c::nextPriceMode);
            ui.toggle("Auction house prices", c.auctionScan, () -> c.auctionScan = !c.auctionScan);
            ui.note("Downloads the auction list from Hypixel while you're on SkyBlock. Turn it off on a slow or limited connection. Right now: " + binscout.AuctionData.status() + ".");
            ui.slider("Background opacity, every menu", c.trackerOpacity, v -> c.trackerOpacity = v);
            ui.button("Move and resize trackers", ">", () -> editHud());
            ui.note("Not affiliated with or endorsed by Hypixel, Mojang or Microsoft.");
        }));
        modules.forEach(m -> pages.addAll(m.pages()));
        return new MenuScreen(pages, start);
    }

    private List<Tracker> enabledTrackers() {
        return trackers.stream().filter(t -> enabled((Module) t)).toList();
    }

    private void editHud() { Screens.open(() -> new HudEditScreen(enabledTrackers())); }

    private void keys() {
        while (Keys.MENU.consumeClick()) Menu.open("General");
        while (Keys.CLAIM_STASH.consumeClick()) Commands.open("pickupstash");
        while (Keys.SEARCH.consumeClick()) Screens.open(() -> new SearchScreen(false));
        while (Keys.SEARCH_BAZAAR.consumeClick()) Screens.open(() -> new SearchScreen(true));
        while (Keys.EDIT_GUI.consumeClick()) editHud();
        while (Keys.PAUSE.consumeClick()) enabledTrackers().stream().filter(t -> t.recent() && Focus.shows(t)).forEach(Tracker::togglePause);
        while (Keys.RESET.consumeClick()) enabledTrackers().stream().filter(t -> t.recent() && Focus.shows(t)).forEach(Tracker::resetTracker);
    }

    /** In the inventory, trackers get pause and reset buttons and items can be clicked away. */
    private void inventoryControls() {
        ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
            if (!(screen instanceof InventoryScreen)) return;
            List<Hud.Hit> hits = new ArrayList<>();
            ScreenEvents.afterExtract(screen).register((s, g, mouseX, mouseY, delta) -> {
                hits.clear();
                for (Tracker t : enabledTrackers())
                    if (t.recent() && Focus.shows(t)) Hud.draw(g, mc.font, t, true, mouseX, mouseY, hits);
            });
            ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> !Hud.click(hits, event.x(), event.y()));
        });
    }

    @Override
    public void onInitializeClient() {
        Keys.init();
        inventoryControls();
        Containers.register(() -> modules.stream().filter(this::enabled).toList());
        modules.forEach(Module::init);
        Menu.opener = page -> Screens.open(() -> menu(page));
        UpdateChecker.check();

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            Screens.tick(mc);
            Commands.tick();
            if (mc.player == null || mc.level == null) return;
            UpdateChecker.tick(mc);
            if (world != mc.level) {
                world = mc.level;
                Place.forget();
                Stash.joined();
                trackers.forEach(Tracker::newLobby);
                Focus.clear();
                warped();
            }
            if (++ticks % 10 == 0) { Place.read(mc); Ranks.tab(Place.tab); }
            if (ticks % 20 == 0) readProfile(mc);
            Market.tick();
            Focus.tick(enabledTrackers());
            keys();
            for (Module m : modules) {
                if (!enabled(m)) continue;
                safely(m, () -> m.tick(mc));
            }
        });

        // before anything is shown, so modules can also keep a message out of chat
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> {
            // this mod's own messages come through here too
            if (!overlay && Stacks.clean(message.getString()).matches("(?s)\\[(SE|FP|BinScout)] .*")) return true;
            if (!overlay) Stash.chat(Stacks.clean(message.getString()));
            // warps inside the same server don't change the world
            if (!overlay && Stacks.clean(message.getString()).matches("(Warping\\.\\.\\.|Warped to .*)")) warped();
            var profile = PROFILE_CHAT.matcher(Stacks.clean(message.getString()));
            if (!overlay && profile.find() && Minecraft.getInstance().player != null)
                Config.INSTANCE.useProfile(profile.group(1) + "@" + Minecraft.getInstance().player.getName().getString());
            if (overlay) Ranks.overlay(Stacks.clean(message.getString()));
            boolean[] hide = new boolean[1];
            for (Module m : modules) if (enabled(m)) safely(m, () -> {
                m.chat(message, overlay);
                if (!overlay && m.hides(message)) hide[0] = true;
            });
            return !hide[0];
        });

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("everythingskyblock", "hud"), (g, delta) -> {
            Minecraft mc = Minecraft.getInstance();
            // hidden while any menu is open (chat stays); the inventory draws its own copy
            if (mc.player == null || !(mc.gui.screen() == null || mc.gui.screen() instanceof ChatScreen)) return;
            for (Tracker t : enabledTrackers())
                if (t.showing() && Focus.shows(t)) Hud.draw(g, mc.font, t, false, 0, 0, null);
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
                root.then(ClientCommands.literal("gui").executes(c -> { editHud(); return 1; }));
                dispatcher.register(root);
            }
        });

        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            modules.forEach(Module::shutdown);
            binscout.AuctionData.save();
            Config.INSTANCE.save();
        });
    }
}
