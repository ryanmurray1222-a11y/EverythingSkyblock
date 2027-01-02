package io.github.miningcomms;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.miningcomms.core.Routes;
import io.github.miningcomms.core.Routes.Point;
import io.github.miningcomms.core.Tracker;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/** Floating names and distances for the active commissions, and for wherever the route is going. */
final class Waypoints {
	private static final int DISTANCE_COLOR = 0xFFFFE066;
	private static final int CLAIM_COLOR = 0xFFFFC857;
	private static final int ROUTE_COLOR = 0xFF55FF7F;
	private static final int DEFAULT_COLOR = 0xFFFF9A8A;
	private static final int BACKGROUND = 0x60000000;
	private static final int FULL_BRIGHT = 0xF000F0;
	private static final Map<String, Integer> COLORS = Map.ofEntries(
			Map.entry("mithril", 0xFF4FD6B0), Map.entry("titanium", 0xFFF2F5FA),
			Map.entry("aquamarine", 0xFF6BB8FF), Map.entry("citrine", 0xFFE0B04F),
			Map.entry("onyx", 0xFFC9B8D8), Map.entry("peridot", 0xFFA6E05A),
			Map.entry("umber", 0xFFE0935A), Map.entry("tungsten", 0xFFC3CAD6),
			Map.entry("glacite", 0xFF7CC8FF));

	/** Labels keep the same size on screen past this distance. */
	private static final double NEAR = 12;
	/** Anything further is drawn at this distance instead, in the same direction, so it is never cut off. */
	private static final double FAR = 48;
	private static final double HIDE_WITHIN = 4;
	private static final float TEXT_SCALE = 0.025F;

	record Spot(Point at, String label, int color) {
	}

	private final Tracker tracker;
	private final Navigator navigator;
	private List<Spot> spots = List.of();

	Waypoints(Tracker tracker, Navigator navigator) {
		this.tracker = tracker;
		this.navigator = navigator;
	}

	List<Spot> spots() {
		return spots;
	}

	void update(LocalPlayer player) {
		if (!tracker.data.showWaypoints) {
			spots = List.of();
			return;
		}
		Point here = Navigator.position(player);
		List<Spot> out = new ArrayList<>();
		// First, so a vein label in the same place does not hide where the route is going.
		if (navigator.isActive()) out.add(new Spot(navigator.target(), name(navigator.label()), ROUTE_COLOR));

		// Commissions are only in the Dwarven Mines, so there is nothing else to show inside a mineshaft or elsewhere.
		if (!tracker.island.equals("Dwarven Mines") || !tracker.isOn() && !navigator.isActive()) {
			spots = out;
			return;
		}

		boolean claim = false;
		for (Map.Entry<String, Double> entry : tracker.active.entrySet()) {
			if (entry.getValue() >= 1) {
				claim = true;
				continue;
			}
			Routes.Destination to = Routes.destinationFor(entry.getKey());
			if (to != null) add(out, here, to, name(to.label()), color(to.label()), tracker.data.waypointsEach);
		}
		if (claim) add(out, here, Routes.claimPoint(), "Claim", CLAIM_COLOR, 1);
		spots = out;
	}

	private void add(List<Spot> out, Point here, Routes.Destination to, String label, int color, int max) {
		for (Point p : navigator.mines().spots(here, to, max)) {
			if (out.stream().noneMatch(spot -> spot.at().distance(p) < 2)) out.add(new Spot(p, label, color));
		}
	}

	private static String name(String label) {
		return label.endsWith(" vein") ? label.substring(0, label.length() - 5) : label;
	}

	private static int color(String label) {
		String text = label.toLowerCase(Locale.ROOT);
		for (Map.Entry<String, Integer> entry : COLORS.entrySet()) {
			// "Glacite Walkers" are mobs, not glacite.
			if (text.contains(entry.getKey()) && !text.contains("walker")) return entry.getValue();
		}
		return DEFAULT_COLOR;
	}

	void render(LevelRenderContext context) {
		if (spots.isEmpty()) return;
		Vec3 camera = context.levelState().cameraRenderState.pos;
		for (Spot spot : spots) {
			label(context, spot.at().x() - camera.x, spot.at().y() + 1.5 - camera.y, spot.at().z() - camera.z, spot.label(), spot.color());
		}
	}

	/** A name with the distance under it, at a place relative to the camera. */
	static void label(LevelRenderContext context, double x, double y, double z, String text, int color) {
		double distance = Math.sqrt(x * x + y * y + z * z);
		if (distance < HIDE_WITHIN) return;
		double pull = Math.min(1, FAR / distance);
		float scale = (float) (TEXT_SCALE * Math.max(1, distance * pull / NEAR));

		PoseStack poses = context.poseStack();
		poses.pushPose();
		// Set on the matrix itself, because the pose stack's own rotate call has a different name in 26.3.
		poses.last().pose().translate((float) (x * pull), (float) (y * pull), (float) (z * pull))
				.rotate(context.levelState().cameraRenderState.orientation)
				.scale(scale, -scale, scale);
		line(context, poses, text, -9, color);
		line(context, poses, Math.round(distance) + "m", 1, DISTANCE_COLOR);
		poses.popPose();
	}

	private static void line(LevelRenderContext context, PoseStack poses, String text, float y, int color) {
		float x = -Minecraft.getInstance().font.width(text) / 2F;
		context.submitNodeCollector().submitText(poses, x, y, Component.literal(text).getVisualOrderText(), false,
				Font.DisplayMode.SEE_THROUGH, FULL_BRIGHT, color, BACKGROUND, 0);
	}
}
