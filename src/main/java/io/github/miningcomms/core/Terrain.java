package io.github.miningcomms.core;

import io.github.miningcomms.core.Routes.Point;
import io.github.miningcomms.core.Routes.Route;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/** Fits a route to the blocks that are really there: follows the floor, and goes around things in the way. */
public final class Terrain {
	/** Returned by {@link Ground} when there is something solid at body height. */
	public static final double BLOCKED = Double.POSITIVE_INFINITY;
	/** Returned by {@link Ground} when there is no floor within reach. */
	public static final double NO_FLOOR = Double.NEGATIVE_INFINITY;

	/** Looks for somewhere to stand at a spot, for someone whose feet are at height y. */
	public interface Ground {
		double at(double x, double y, double z);
	}

	/** Blocks of clear route kept on each side of an obstacle, to leave room to turn. */
	private static final int TURN_ROOM = (int) (3 / Routes.STEP);
	private static final int BLEND = (int) (4 / Routes.STEP);
	private static final double DETOUR_CURVE = 1.1;
	private static final int MAX_SEARCH = 2500;
	private static final double MAX_DETOUR = 14;

	private Terrain() {
	}

	/**
	 * Walks along points from..to, writing the floor height at each. Never climbs more than a jump at a time,
	 * so the line cannot leap on top of a gemstone.
	 *
	 * @return which of the points are inside something solid
	 */
	public static boolean[] walk(List<Point> points, double[] floors, int from, int to, Ground ground) {
		boolean[] blocked = new boolean[points.size()];
		double feet = from > 0 && !Double.isNaN(floors[from - 1]) ? floors[from - 1] : points.get(from).y();
		for (int i = from; i < to; i++) {
			Point p = points.get(i);
			double found = ground.at(p.x(), feet, p.z());
			if ((found == BLOCKED || found == NO_FLOOR) && Math.abs(p.y() - feet) > 1.3) {
				// The map may know about a climb or a drop here, so try again from its height.
				double planned = ground.at(p.x(), p.y(), p.z());
				if (planned != BLOCKED) found = planned == NO_FLOOR ? p.y() : planned;
			}
			if (found == BLOCKED) {
				blocked[i] = true;
			} else {
				feet = found == NO_FLOOR ? p.y() : found;
			}
			floors[i] = feet;
		}
		return blocked;
	}

	/** @return the route with the first obstacle between from and to avoided, or null if there is no way around */
	public static Route avoid(Route route, double[] floors, boolean[] blocked, int from, int to, Ground ground) {
		List<Point> points = route.points();
		int first = firstBlocked(blocked, from, to);
		if (first < 0) return null;
		// Gaps between close obstacles are too small to weave through, so treat them as one.
		int last = first;
		for (int i = first; i < to && i <= last + TURN_ROOM * 2; i++) {
			if (blocked[i]) last = i;
		}
		int start = Math.max(from, first - TURN_ROOM);
		int end = last + TURN_ROOM;
		// The last spot is often inside the vein itself, so stopping next to it is enough.
		boolean toEnd = end >= points.size() - 1;
		if (toEnd) end = points.size() - 1;
		if (end >= to && !toEnd) return null;

		List<Point> around = search(points.get(start), floors[start], points.get(end), floors[end], toEnd, ground);
		if (around == null) return null;

		int blendStart = Math.max(from, start - BLEND);
		int blendEnd = Math.min(points.size() - 1, end + BLEND);
		List<Point> section = new ArrayList<>(points.subList(blendStart, start + 1));
		section.addAll(around);
		if (!toEnd) section.addAll(points.subList(end, blendEnd + 1));
		List<Point> smooth = Routes.curve(new Route(route.target(), section, 0), DETOUR_CURVE).points();

		List<Point> out = new ArrayList<>(points.subList(0, blendStart));
		out.addAll(smooth);
		if (!toEnd) out.addAll(points.subList(blendEnd + 1, points.size()));
		double length = 0;
		for (int i = 1; i < out.size(); i++) length += out.get(i - 1).distance(out.get(i));
		return new Route(route.target(), out, length);
	}

	/**
	 * Moves the measured part of a route onto the floor. Otherwise, on slopes, the point closest to the player
	 * could be one they have already passed.
	 */
	public static Route settle(Route route, double[] floors, boolean[] blocked, int from, int to) {
		List<Point> points = new ArrayList<>(route.points());
		for (int i = from; i < to; i++) {
			Point p = points.get(i);
			if (!blocked[i]) points.set(i, new Point(p.x(), floors[i], p.z()));
		}
		double length = 0;
		for (int i = 1; i < points.size(); i++) length += points.get(i - 1).distance(points.get(i));
		return new Route(route.target(), points, length);
	}

	public static int firstBlocked(boolean[] blocked, int from, int to) {
		for (int i = from; i < to; i++) {
			if (blocked[i]) return i;
		}
		return -1;
	}

	private record Cell(int x, int z, int halfY) {
	}

	private record Step(Cell cell, double cost, double guess) {
	}

	/** Finds a walkable way between two points, one block at a time. */
	private static List<Point> search(Point from, double fromY, Point to, double toY, boolean near, Ground ground) {
		Map<Cell, Double> heights = new HashMap<>();
		Map<Cell, Double> costs = new HashMap<>();
		Map<Cell, Cell> previous = new HashMap<>();
		Set<Cell> done = new HashSet<>();
		PriorityQueue<Step> queue = new PriorityQueue<>((a, b) -> Double.compare(a.guess, b.guess));
		Cell start = cell(from.x(), fromY, from.z());
		heights.put(start, fromY);
		costs.put(start, 0.0);
		queue.add(new Step(start, 0, 0));
		double reach = near ? 2.5 : 0.9;

		while (!queue.isEmpty() && done.size() < MAX_SEARCH) {
			Step step = queue.poll();
			Cell cell = step.cell;
			if (!done.add(cell)) continue;
			double feet = heights.get(cell);
			double left = Math.hypot(cell.x + 0.5 - to.x(), cell.z + 0.5 - to.z());
			if (left <= reach && Math.abs(feet - toY) <= (near ? 4 : 2)) return path(cell, start, previous, heights);

			double[] sides = new double[9];
			int walls = 0;
			for (int i = 0; i < 9; i++) {
				if (i == 4) continue;
				sides[i] = ground.at(cell.x + i % 3 - 1 + 0.5, feet, cell.z + i / 3 - 1 + 0.5);
				if (sides[i] == BLOCKED) walls++;
			}
			for (int i = 0; i < 9; i++) {
				if (i == 4 || !walkable(sides[i])) continue;
				int dx = i % 3 - 1;
				int dz = i / 3 - 1;
				// No squeezing diagonally past corners.
				if (dx != 0 && dz != 0 && (!walkable(sides[3 + dx + 1]) || !walkable(sides[(dz + 1) * 3 + 1]))) continue;
				Cell next = cell(cell.x + dx + 0.5, sides[i], cell.z + dz + 0.5);
				if (done.contains(next)) continue;
				double x = next.x + 0.5;
				double z = next.z + 0.5;
				if (Math.min(Math.hypot(x - from.x(), z - from.z()), Math.hypot(x - to.x(), z - to.z())) > MAX_DETOUR) continue;
				// Climbing and hugging walls cost extra, so an open level way wins.
				double cost = step.cost + Math.hypot(dx, dz) + Math.abs(sides[i] - feet) * 1.5 + walls * 0.15;
				if (cost >= costs.getOrDefault(next, Double.MAX_VALUE)) continue;
				costs.put(next, cost);
				heights.put(next, sides[i]);
				previous.put(next, cell);
				queue.add(new Step(next, cost, cost + Math.hypot(x - to.x(), z - to.z())));
			}
		}
		return null;
	}

	private static boolean walkable(double height) {
		return height != BLOCKED && height != NO_FLOOR;
	}

	private static Cell cell(double x, double y, double z) {
		return new Cell((int) Math.floor(x), (int) Math.floor(z), (int) Math.round(y * 2));
	}

	private static List<Point> path(Cell end, Cell start, Map<Cell, Cell> previous, Map<Cell, Double> heights) {
		List<Point> out = new ArrayList<>();
		for (Cell c = end; c != null && !c.equals(start); c = previous.get(c)) out.add(new Point(c.x + 0.5, heights.get(c), c.z + 0.5));
		return out.reversed();
	}

	/** An empty set of floor heights for a route, all still to be measured. */
	public static double[] unknown(Route route) {
		double[] floors = new double[route.points().size()];
		Arrays.fill(floors, Double.NaN);
		return floors;
	}
}
