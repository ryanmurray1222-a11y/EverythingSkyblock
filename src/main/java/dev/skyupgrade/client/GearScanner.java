package dev.skyupgrade.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;

import dev.skyupgrade.core.GameData;
import dev.skyupgrade.core.MenuReader;
import dev.skyupgrade.core.OwnedItem;

/** Reads gear from menus while the player has them open. It never clicks, moves or sends anything. */
final class GearScanner {
	private static final int PLAYER_SLOTS = 36;
	private static final int SCAN_TICKS = 5;

	private GearScanner() {
	}

	static void register() {
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (!(screen instanceof AbstractContainerScreen<?> menu) || !bazaarhelper.BazaarHelper.isOnSkyBlock()) return;
			String title = screen.getTitle().getString().trim();
			if (!MenuReader.isStorage(title) && !MenuReader.isLevels(title) && !MenuReader.isAttributes(title)) {
				return;
			}

			int[] ticks = {0};
			// Items arrive shortly after the menu opens and can change while it is open, so look repeatedly.
			ScreenEvents.afterTick(screen).register(open -> {
				if (++ticks[0] % SCAN_TICKS == 0) scanMenu(menu, title);
			});
			ScreenEvents.remove(screen).register(closed -> {
				scanMenu(menu, title);
				scanInventory(client);
				GearStore.save();
				UpgradeModule.LOGGER.info("Read menu \"{}\", {} items known", title, GearStore.allItems().size());
			});
		});

	}

	static void scanInventory(Minecraft client) {
		if (client.player == null || !bazaarhelper.BazaarHelper.isOnSkyBlock()) return;
		List<OwnedItem> items = new ArrayList<>();
		var inventory = client.player.getInventory();
		// Includes worn armor.
		for (int i = 0; i < inventory.getContainerSize(); i++) addItem(inventory.getItem(i), items);
		GameData data = DataService.data();
		List<OwnedItem> rift = data == null ? List.of() : items.stream().filter(item -> data.isRift(item.id)).toList();
		if (!rift.isEmpty()) GearStore.merge("Rift", rift);
		// The Rift has its own inventory, which shouldn't replace the normal one.
		if (rift.size() * 2 <= items.size()) GearStore.put("Inventory", items);
	}

	private static void scanMenu(AbstractContainerScreen<?> menu, String title) {
		List<Slot> slots = menu.getMenu().slots;
		List<OwnedItem> items = new ArrayList<>();
		boolean loaded = false;
		for (int i = 0; i < slots.size() - PLAYER_SLOTS; i++) {
			ItemStack stack = slots.get(i).getItem();
			if (stack.isEmpty()) continue;
			loaded = true;
			if (MenuReader.isLevels(title)) {
				MenuReader.readLevel(title, stack.getHoverName().getString(), lore(stack), GearStore.profile().levels);
			} else if (MenuReader.isAttributes(title)) {
				MenuReader.readAttribute(stack.getHoverName().getString(), GearStore.profile().attributes);
			} else {
				addItem(stack, items);
			}
		}
		// Nothing has arrived from the server yet, so keep what was known before.
		if (!loaded) return;
		if (MenuReader.isLevels(title) || MenuReader.isAttributes(title)) GearStore.markChanged();
		else if (title.startsWith(MenuReader.PETS) && !title.contains("/")) GearStore.merge(title, items);
		else GearStore.put(title, items);
	}

	private static String lore(ItemStack stack) {
		ItemLore lore = stack.get(DataComponents.LORE);
		return lore == null ? "" : lore.lines().stream().map(Component::getString).collect(Collectors.joining("\n"));
	}

	private static void addItem(ItemStack stack, List<OwnedItem> items) {
		if (stack.isEmpty()) return;
		CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
		if (custom == null) return;
		CompoundTag tag = custom.copyTag();
		String id = tag.getStringOr("id", "");
		if (id.isEmpty()) return;

		OwnedItem item = new OwnedItem();
		item.id = id;
		item.uuid = tag.getStringOr("uuid", "");
		item.name = stack.getHoverName().getString();
		item.reforge = tag.getStringOr("modifier", "");
		item.recombobulated = tag.getIntOr("rarity_upgrades", 0) > 0;
		item.hotPotatoBooks = tag.getIntOr("hot_potato_count", 0);

		item.stars = tag.getIntOr("upgrade_level", tag.getIntOr("dungeon_item_level", 0));
		item.dungeonized = tag.getIntOr("dungeon_item", 0) > 0;

		CompoundTag enchants = tag.getCompoundOrEmpty("enchantments");
		for (String enchant : enchants.keySet()) item.enchants.put(enchant, enchants.getIntOr(enchant, 0));

		putPart(item, "engine", tag.getStringOr("drill_part_engine", ""));
		for (String slot : List.of("line", "hook", "sinker")) {
			putPart(item, slot, tag.getCompoundOrEmpty(slot).getStringOr("part", ""));
		}
		readGems(item, tag.getCompoundOrEmpty("gems"));
		if (id.equals("PET")) {
			Tag petInfo = tag.get("petInfo");
			if (petInfo != null) item.pet = MenuReader.readPet(tag.getStringOr("petInfo", petInfo.toString()));
		}
		items.add(item);
	}

	private static void putPart(OwnedItem item, String slot, String part) {
		if (!part.isEmpty()) item.parts.put(slot, part.toUpperCase(Locale.ROOT));
	}

	private static void readGems(OwnedItem item, CompoundTag gems) {
		for (String key : gems.keySet()) {
			if (key.equals("unlocked_slots")) {
				Tag unlocked = gems.get(key);
				// A list of slot names, written like ["JADE_0","AMBER_0"].
				if (unlocked != null) {
					for (String slot : unlocked.toString().split("[^A-Z0-9_]+")) {
						if (!slot.isEmpty()) item.unlockedGemSlots.add(slot);
					}
				}
				continue;
			}
			if (key.endsWith("_gem")) continue;
			// The quality is either plain text or inside a compound, depending on the item's age.
			String quality = gems.getStringOr(key, gems.getCompoundOrEmpty(key).getStringOr("quality", ""));
			if (quality.isEmpty()) continue;
			// Slots that take several gems store which one under a second key.
			String gem = gems.getStringOr(key + "_gem", key.replaceFirst("_\\d+$", ""));
			item.gems.put(key, quality + ":" + gem);
		}
	}
}
