package io.github.miningcomms;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.miningcomms.core.Routes.Point;
import io.github.miningcomms.core.Tracker;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;

/**
 * Marks the frozen corpses in a Glacite Mineshaft. A corpse is only marked once the player has had a clear view of
 * it, and then stays marked until it is looted.
 */
final class Corpses {
	private enum Type {
		LAPIS("Lapis", "LAPIS_ARMOR_HELMET", "", 0xFF6F8CFF),
		UMBER("Umber", "ARMOR_OF_YOG_HELMET", "Umber Key", 0xFFE0935A),
		TUNGSTEN("Tungsten", "MINERAL_HELMET", "Tungsten Key", 0xFFC3CAD6),
		VANGUARD("Vanguard", "VANGUARD_HELMET", "Skeleton Key", 0xFF7FE9F0);

		final String title;
		final String helmet;
		final String key;
		final int color;

		Type(String title, String helmet, String key, int color) {
			this.title = title;
			this.helmet = helmet;
			this.key = key;
			this.color = color;
		}

		static Type wearing(String helmet) {
			for (Type type : values()) {
				if (type.helmet.equals(helmet)) return type;
			}
			return null;
		}
	}

	private static final class Corpse {
		final Type type;
		final Point at;
		boolean looted;

		Corpse(Type type, Point at) {
			this.type = type;
			this.at = at;
		}
	}

	private static final double HALF_WIDTH = 0.45;
	private static final double HEIGHT = 2;
	private static final double EDGE = 0.025;
	private static final int FILL_ALPHA = 0x50000000;

	private final Tracker tracker;
	private final List<Corpse> found = new ArrayList<>();

	Corpses(Tracker tracker) {
		this.tracker = tracker;
	}

	/** Every mineshaft is a new server. */
	void clear() {
		found.clear();
	}

	/** @return a message for corpses that have just come into view, or null */
	String scan(Minecraft client) {
		LocalPlayer player = client.player;
		if (!tracker.data.highlightCorpses || !tracker.inMineshaft() || player == null || client.level == null) return null;
		List<String> names = new ArrayList<>();
		for (Entity entity : client.level.entitiesForRendering()) {
			if (!(entity instanceof ArmorStand stand) || stand.isInvisible() || stand.hasCustomName()) continue;
			Type type = Type.wearing(stand.getItemBySlot(EquipmentSlot.HEAD)
					.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getStringOr("id", ""));
			if (type == null) continue;
			Point at = new Point(stand.getX(), stand.getY(), stand.getZ());
			if (found.stream().anyMatch(c -> c.at.distance(at) < 1) || !player.hasLineOfSight(stand)) continue;
			found.add(new Corpse(type, at));
			names.add(type.title + " Corpse" + (type.key.isEmpty() ? "" : " (" + type.key + ")") + ", "
					+ Math.round(at.distance(Navigator.position(player))) + "m away");
		}
		return names.isEmpty() ? null : "Found: " + String.join("; ", names) + ".";
	}

	/** The loot message does not say which corpse it was, but it is always the one next to the player. */
	void onLooted(String title, LocalPlayer player) {
		Point me = Navigator.position(player);
		found.stream().filter(c -> !c.looted && c.type.title.equals(title))
				.min(Comparator.comparingDouble(c -> c.at.distance(me))).ifPresent(c -> c.looted = true);
	}

	void render(LevelRenderContext context) {
		if (!tracker.data.highlightCorpses || !tracker.inMineshaft()) return;
		List<Corpse> left = found.stream().filter(c -> !c.looted).toList();
		if (left.isEmpty()) return;
		Vec3 camera = context.levelState().cameraRenderState.pos;
		PoseStack poses = context.poseStack();
		poses.pushPose();
		context.submitNodeCollector().submitCustomGeometry(poses, RenderTypes.debugFilledBox(), (pose, buffer) -> {
			for (Corpse c : left) highlight(pose, buffer, c.at.x() - camera.x, c.at.y() - camera.y, c.at.z() - camera.z, c.type.color);
		});
		poses.popPose();
		for (Corpse c : left) {
			Waypoints.label(context, c.at.x() - camera.x, c.at.y() + HEIGHT + 0.5 - camera.y, c.at.z() - camera.z,
					c.type.title + " Corpse", c.type.color);
		}
	}

	/** A see-through box with solid edges. */
	private static void highlight(PoseStack.Pose pose, VertexConsumer buffer, double x, double y, double z, int color) {
		double w = HALF_WIDTH;
		box(pose, buffer, x - w, y, z - w, x + w, y + HEIGHT, z + w, color & 0xFFFFFF | FILL_ALPHA);
		for (int sx = -1; sx <= 1; sx += 2) {
			for (int sz = -1; sz <= 1; sz += 2) {
				bar(pose, buffer, x + sx * w, y, z + sz * w, x + sx * w, y + HEIGHT, z + sz * w, color);
			}
			for (double edgeY : new double[] {y, y + HEIGHT}) {
				bar(pose, buffer, x + sx * w, edgeY, z - w, x + sx * w, edgeY, z + w, color);
				bar(pose, buffer, x - w, edgeY, z + sx * w, x + w, edgeY, z + sx * w, color);
			}
		}
	}

	private static void bar(PoseStack.Pose pose, VertexConsumer buffer, double x1, double y1, double z1,
			double x2, double y2, double z2, int color) {
		box(pose, buffer, x1 - EDGE, y1 - EDGE, z1 - EDGE, x2 + EDGE, y2 + EDGE, z2 + EDGE, color);
	}

	private static void box(PoseStack.Pose pose, VertexConsumer buffer, double x1, double y1, double z1,
			double x2, double y2, double z2, int color) {
		quad(pose, buffer, color, x1, y1, z1, x2, y1, z1, x2, y2, z1, x1, y2, z1);
		quad(pose, buffer, color, x2, y1, z2, x1, y1, z2, x1, y2, z2, x2, y2, z2);
		quad(pose, buffer, color, x1, y1, z2, x1, y1, z1, x1, y2, z1, x1, y2, z2);
		quad(pose, buffer, color, x2, y1, z1, x2, y1, z2, x2, y2, z2, x2, y2, z1);
		quad(pose, buffer, color, x1, y2, z1, x2, y2, z1, x2, y2, z2, x1, y2, z2);
		quad(pose, buffer, color, x1, y1, z2, x2, y1, z2, x2, y1, z1, x1, y1, z1);
	}

	private static void quad(PoseStack.Pose pose, VertexConsumer buffer, int color, double... xyz) {
		for (int i = 0; i < 12; i += 3) {
			buffer.addVertex(pose, (float) xyz[i], (float) xyz[i + 1], (float) xyz[i + 2]).setColor(color);
		}
	}
}
