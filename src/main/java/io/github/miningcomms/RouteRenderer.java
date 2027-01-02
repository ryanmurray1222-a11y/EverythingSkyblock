package io.github.miningcomms;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.miningcomms.core.Data;
import io.github.miningcomms.core.Routes;
import io.github.miningcomms.core.Routes.Point;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.phys.Vec3;

/** Draws the route as a flat strip crossed with an upright one, so it can be seen from every angle. */
final class RouteRenderer {
	private static final int COLOR = 0xFF55FF7F;
	/** Route points per drawn piece. Higher is chunkier and lighter to draw; 4 is one piece per block. */
	private static final int DETAIL = 4;
	/** How much wider the line gets per block away, so the far end does not thin out to nothing. */
	private static final double GROWTH = 0.05;
	/** The line starts this far ahead and takes this long to swing from the player onto the route. */
	private static final double START = 1;
	private static final double JOIN = 7;

	private final Navigator navigator;
	private final Data data;

	RouteRenderer(Navigator navigator, Data data) {
		this.navigator = navigator;
		this.data = data;
	}

	void render(LevelRenderContext context) {
		if (!navigator.isActive() || navigator.line().size() < 3) return;
		Vec3 camera = context.levelState().cameraRenderState.pos;
		// Everything is worked out here, relative to the camera, because drawing happens later.
		Shape shape = shape(navigator.line(), navigator.lineStart(), data.lineHeight / 100.0, data.lineWidth / 100.0, camera.x, camera.y, camera.z);
		PoseStack poses = context.poseStack();
		poses.pushPose();
		context.submitNodeCollector().submitCustomGeometry(poses, RenderTypes.debugFilledBox(),
				(pose, buffer) -> draw(pose, buffer, shape));
		poses.popPose();
	}

	/** The centre of the line at each point, its sideways and upward directions, and half its width. */
	record Shape(double[] x, double[] y, double[] z, double[][] side, double[][] up, double[] radius, int offset) {
	}

	static Shape shape(List<Point> line, int lineStart, double height, double width, double camX, double camY, double camZ) {
		int skip = Math.min(line.size() - 3, (int) (START / Routes.STEP));
		int n = line.size() - skip;
		double[] x = new double[n];
		double[] y = new double[n];
		double[] z = new double[n];
		double[] radius = new double[n];
		// The player is rarely exactly on the route, so bend the near end towards them.
		double pullX = camX - line.getFirst().x();
		double pullZ = camZ - line.getFirst().z();
		double pull = Math.sqrt(pullX * pullX + pullZ * pullZ);
		double limit = pull > 6 ? 6 / pull : 1;
		for (int i = 0; i < n; i++) {
			Point p = line.get(i + skip);
			double along = (i + skip) * Routes.STEP;
			double join = 1 - ease(along / JOIN);
			x[i] = p.x() + pullX * limit * join - camX;
			y[i] = p.y() + height - camY;
			z[i] = p.z() + pullZ * limit * join - camZ;
			double distance = Math.sqrt(x[i] * x[i] + y[i] * y[i] + z[i] * z[i]);
			radius[i] = width / 2 * (1 + distance * GROWTH);
		}

		double[][] side = new double[n][];
		double[][] up = new double[n][];
		double[] last = {1, 0, 0};
		for (int i = 0; i < n; i++) {
			int before = Math.max(0, i - 1);
			int after = Math.min(n - 1, i + 1);
			double dx = x[after] - x[before];
			double dy = y[after] - y[before];
			double dz = z[after] - z[before];
			double flat = Math.sqrt(dx * dx + dz * dz);
			double length = Math.sqrt(flat * flat + dy * dy);
			// Going straight up or down has no sideways direction of its own, so keep the previous one.
			if (flat > 0.02) last = new double[] {-dz / flat, 0, dx / flat};
			side[i] = last;
			if (length < 1e-6) {
				up[i] = new double[] {0, 1, 0};
				continue;
			}
			// Square to both the line and the sideways direction, so the strips keep their width on slopes.
			up[i] = new double[] {-last[2] * dy / length, (last[2] * dx - last[0] * dz) / length, last[0] * dy / length};
		}
		return new Shape(x, y, z, side, up, radius, (lineStart + skip) % DETAIL);
	}

	/** Goes from 0 to 1 with a soft start and finish. */
	private static double ease(double f) {
		double c = Math.clamp(f, 0.0, 1.0);
		return c * c * (3 - 2 * c);
	}

	private static void draw(PoseStack.Pose pose, VertexConsumer buffer, Shape s) {
		int last = s.x.length - 1;
		int next;
		for (int i = 0; i < last; i = next) {
			// Pieces join at fixed places on the route, so bends stay still while the player moves.
			next = Math.min(last, i + DETAIL - (i + s.offset) % DETAIL);
			strip(pose, buffer, s, s.side, i, next);
			strip(pose, buffer, s, s.up, i, next);
		}
	}

	/** One piece of a strip, drawn on both faces. */
	private static void strip(PoseStack.Pose pose, VertexConsumer buffer, Shape s, double[][] out, int i, int next) {
		corner(pose, buffer, s, out, i, -1);
		corner(pose, buffer, s, out, i, 1);
		corner(pose, buffer, s, out, next, 1);
		corner(pose, buffer, s, out, next, -1);
		corner(pose, buffer, s, out, next, -1);
		corner(pose, buffer, s, out, next, 1);
		corner(pose, buffer, s, out, i, 1);
		corner(pose, buffer, s, out, i, -1);
	}

	private static void corner(PoseStack.Pose pose, VertexConsumer buffer, Shape s, double[][] out, int i, int direction) {
		double r = s.radius[i] * direction;
		buffer.addVertex(pose, (float) (s.x[i] + out[i][0] * r), (float) (s.y[i] + out[i][1] * r),
				(float) (s.z[i] + out[i][2] * r)).setColor(COLOR);
	}
}
