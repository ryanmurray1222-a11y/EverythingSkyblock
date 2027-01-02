package io.github.miningcomms.core;

import com.google.gson.Gson;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds walking routes over a pre-made map of the Dwarven Mines and Glacite Tunnels. */
public class Routes {
	public record Point(double x, double y, double z) {
		public double distance(Point o) {
			return Math.sqrt((x - o.x) * (x - o.x) + (y - o.y) * (y - o.y) + (z - o.z) * (z - o.z));
		}
	}

	/** Short field names match routes.json: position, kind, area, neighbours as [id, length]. */
	public static class Node {
		double[] p;
		String k = "";
		String a = "";
		double[][] n;

		Point point() {
			// The map stores block corners; routes should run through the middle.
			return new Point(p[0] + 0.5, p[1], p[2] + 0.5);
		}
	}

	/** Where a commission can be done. */
	public record Destination(String label, Predicate<Node> matches) {
	}

	public record Route(int target, List<Point> points, double length) {
	}

	private static final Pattern AREA_ORE = Pattern.compile("(Lava Springs|Cliffside Veins|Rampart's Quarry|Upper Mines|Royal Mines) (Mithril|Titanium)", Pattern.CASE_INSENSITIVE);
	private static final Pattern MATERIAL = Pattern.compile("(Aquamarine|Citrine|Onyx|Peridot|Umber|Tungsten)(?: Gemstone)? Collector", Pattern.CASE_INSENSITIVE);

	private final Node[] nodes;

	private Routes(Node[] nodes) {
		this.nodes = nodes;
	}

	/** A map with nothing on it, where every route is a straight line. */
	public static Routes empty() {
		return new Routes(new Node[0]);
	}

	public Routes(Reader json) {
		nodes = new Gson().fromJson(json, Node[].class);
	}

	/** @return where to do the commission, or null if it has no fixed place. */
	public static Destination destinationFor(String commission) {
		String name = Tracker.strip(commission).strip();
		Matcher ore = AREA_ORE.matcher(name);
		if (ore.matches()) {
			String area = ore.group(1);
			// Titanium appears in place of mithril, so both use the mithril veins.
			return new Destination(name, n -> n.k.equals("Mithril") && n.a.equalsIgnoreCase(area));
		}
		Matcher material = MATERIAL.matcher(name);
		if (material.matches()) {
			String kind = material.group(1);
			return new Destination(kind + " vein", n -> n.k.equalsIgnoreCase(kind));
		}
		return switch (name.toLowerCase(java.util.Locale.ROOT)) {
			case "mithril miner", "titanium miner" -> new Destination("Mithril vein", n -> n.k.equals("Mithril") && !n.a.isEmpty());
			case "glacite collector" -> new Destination("Great Glacite Lake", n -> n.k.equals("Great Glacite Lake"));
			case "goblin slayer" -> new Destination("Goblins", n -> n.k.equals("Goblin"));
			case "goblin raid", "goblin raid slayer" -> new Destination("Goblin Raid", n -> n.k.equals("Goblin Raid"));
			case "glacite walker slayer" -> new Destination("Glacite Walkers", n -> n.k.equals("Glacite Walker"));
			case "treasure hoarder puncher" -> new Destination("Treasure Hoarders", n -> n.k.equals("Treasure Hoarder"));
			case "mines slayer" -> new Destination("Mobs", n -> n.k.equals("Goblin") || n.k.equals("Glacite Walker"));
			default -> null;
		};
	}

	public static Destination claimPoint() {
		return new Destination("Emissary (claim)", n -> n.k.equals("Emissary"));
	}

	/** The Tunnels share a server with the Dwarven Mines and start south of the base camp. */
	public static boolean isInTunnels(double y, double z) {
		return z > 190 && y > 112;
	}

	/** The closest matching places in a straight line, on the same side of the base camp as the player. */
	public List<Point> spots(Point from, Destination to, int max) {
		List<Point> found = new ArrayList<>();
		for (Node node : nodes) {
			Point p = node.point();
			if (to.matches().test(node) && isInTunnels(p.y, p.z) == isInTunnels(from.y, from.z)) found.add(p);
		}
		found.sort((a, b) -> Double.compare(a.distance(from), b.distance(from)));
		List<Point> out = new ArrayList<>();
		for (Point p : found) {
			if (out.size() >= max) break;
			// Veins right next to each other only need one label.
			if (out.stream().allMatch(o -> o.distance(p) >= 8)) out.add(p);
		}
		return out;
	}

	/** Route to the closest matching place by walking distance, ignoring places already skipped. */
	public Route find(Point from, Destination to, Set<Integer> skip, Predicate<Point> visible) {
		return search(from, i -> !skip.contains(i) && to.matches().test(nodes[i]), visible);
	}

	public Route findTo(Point from, int target, Predicate<Point> visible) {
		return search(from, i -> i == target, visible);
	}

	/** Route to an exact spot: along the map to the closest point that can be reached, then straight there. */
	public Route findPoint(Point from, Point goal, Predicate<Point> visible) {
		Route direct = new Route(-1, List.of(from, goal), from.distance(goal));
		if (nodes.length == 0 || direct.length < 16 && visible.test(goal)) return direct;
		Spread spread = spread(from, i -> false, visible);
		double nearest = Double.MAX_VALUE;
		for (int i = 0; i < nodes.length; i++) {
			if (spread.cost[i] < Double.MAX_VALUE) nearest = Math.min(nearest, gap(nodes[i].point(), goal));
		}
		// Nothing on the map is closer than the player already is.
		if (nearest >= gap(from, goal)) return direct;
		int best = -1;
		double bestCost = Double.MAX_VALUE;
		for (int i = 0; i < nodes.length; i++) {
			double left = gap(nodes[i].point(), goal);
			// Only points right by the goal: a long straight line at the end could go through walls.
			if (spread.cost[i] == Double.MAX_VALUE || left > nearest + 5) continue;
			double cost = spread.cost[i] + left * 2;
			if (cost < bestCost) {
				bestCost = cost;
				best = i;
			}
		}
		Route route = build(from, best, spread.previous);
		List<Point> points = new ArrayList<>(route.points);
		double last = points.getLast().distance(goal);
		if (last > 0.1) points.add(goal);
		return new Route(-1, points, route.length + last);
	}

	/** The usual height of the ground around a column, for coordinates given without one. */
	public double heightNear(double x, double z, double fallback) {
		double best = 30;
		double height = fallback;
		for (Node node : nodes) {
			// Where there are several floors, prefer the one the player is on.
			double d = Math.hypot(node.p[0] - x, node.p[2] - z) + Math.abs(node.p[1] - fallback) * 0.2;
			if (d < best) {
				best = d;
				height = node.p[1];
			}
		}
		return height;
	}

	/** Distance where height counts for more, because a height difference usually means another floor. */
	private static double gap(Point a, Point b) {
		return a.distance(b) + Math.abs(a.y - b.y) * 2;
	}

	/** How far the player is from a route, and what is left of it from there. */
	public record Progress(double offBy, Point closest, int index, Route rest) {
	}

	public static Progress follow(Route route, Point here) {
		List<Point> points = route.points;
		double best = Double.MAX_VALUE;
		int segment = 1;
		Point closest = points.getFirst();
		for (int i = 1; i < points.size(); i++) {
			Point a = points.get(i - 1);
			Point b = points.get(i);
			double dx = b.x - a.x;
			double dy = b.y - a.y;
			double dz = b.z - a.z;
			double squared = dx * dx + dy * dy + dz * dz;
			double f = squared == 0 ? 0 : ((here.x - a.x) * dx + (here.y - a.y) * dy + (here.z - a.z) * dz) / squared;
			f = Math.clamp(f, 0.0, 1.0);
			Point p = new Point(a.x + dx * f, a.y + dy * f, a.z + dz * f);
			double d = p.distance(here);
			// On a tie, such as standing on a corner, take the later part so the line never points back.
			if (d <= best + 1e-6) {
				best = d;
				segment = i;
				closest = p;
			}
		}
		List<Point> rest = new ArrayList<>();
		rest.add(closest);
		rest.addAll(points.subList(segment, points.size()));
		double length = here.distance(closest);
		for (int i = 1; i < rest.size(); i++) length += rest.get(i - 1).distance(rest.get(i));
		return new Progress(best, closest, segment, new Route(route.target, rest, length));
	}

	/** Nodes further away than this are not worth a line-of-sight check. */
	private static final double LOOK_DISTANCE = 30;
	private static final int MAX_LOOKS = 60;
	/** Extra blocks added to a node behind a wall, so one in the open is preferred. */
	private static final double HIDDEN_PENALTY = 25;

	private Route search(Point from, Predicate<Integer> isTarget, Predicate<Point> visible) {
		Spread spread = spread(from, isTarget, visible);
		return spread.hit < 0 ? null : build(from, spread.hit, spread.previous);
	}

	/** Walking cost to every point, the point before each, and the first target reached or -1. */
	private record Spread(double[] cost, int[] previous, int hit) {
	}

	private Spread spread(Point from, Predicate<Integer> isTarget, Predicate<Point> visible) {
		double nearest = Double.MAX_VALUE;
		double[] gap = new double[nodes.length];
		for (int i = 0; i < nodes.length; i++) {
			gap[i] = gap(nodes[i].point(), from);
		}
		// After a teleport the closest point is often through a wall or on another floor.
		List<Integer> close = new ArrayList<>();
		for (int i = 0; i < nodes.length; i++) {
			if (gap[i] < LOOK_DISTANCE) close.add(i);
		}
		close.sort((a, b) -> Double.compare(gap[a], gap[b]));
		for (int i = 0; i < close.size(); i++) {
			if (i >= MAX_LOOKS || !visible.test(nodes[close.get(i)].point())) gap[close.get(i)] += HIDDEN_PENALTY;
		}
		for (double g : gap) nearest = Math.min(nearest, g);

		double[] cost = new double[nodes.length];
		int[] previous = new int[nodes.length];
		Arrays.fill(cost, Double.MAX_VALUE);
		Arrays.fill(previous, -1);
		record Entry(double cost, int node) {
		}
		PriorityQueue<Entry> queue = new PriorityQueue<>((a, b) -> Double.compare(a.cost, b.cost));
		for (int i = 0; i < nodes.length; i++) {
			if (gap[i] > nearest + 8) continue;
			cost[i] = gap[i] * 2;
			queue.add(new Entry(cost[i], i));
		}

		Set<Integer> settled = new HashSet<>();
		while (!queue.isEmpty()) {
			Entry e = queue.poll();
			if (!settled.add(e.node)) continue;
			if (isTarget.test(e.node)) return new Spread(cost, previous, e.node);
			for (double[] edge : nodes[e.node].n) {
				int next = (int) edge[0];
				double c = e.cost + edge[1];
				if (c < cost[next]) {
					cost[next] = c;
					previous[next] = e.node;
					queue.add(new Entry(c, next));
				}
			}
		}
		return new Spread(cost, previous, -1);
	}

	private Route build(Point from, int target, int[] previous) {
		List<Point> points = new ArrayList<>();
		for (int i = target; i >= 0; i = previous[i]) points.add(nodes[i].point());
		points.add(from);
		Collections.reverse(points);
		double length = 0;
		for (int i = 1; i < points.size(); i++) length += points.get(i - 1).distance(points.get(i));
		return new Route(target, points, length);
	}

	/** Distance between points on a curved route. */
	public static final double STEP = 0.25;
	/** How far the curve spreads around each corner, in blocks. Higher is more flowing but cuts corners more. */
	private static final double CURVE = 2.5;

	/** Turns a route made of straight pieces into one flowing curve with the same start and end. */
	public static Route curve(Route route) {
		return curve(route, CURVE);
	}

	static Route curve(Route route, double spread) {
		List<Point> even = new ArrayList<>();
		even.add(route.points.getFirst());
		even.addAll(trail(route, STEP, Double.MAX_VALUE));
		Point end = route.points.getLast();
		if (even.size() > 1 && even.getLast().distance(end) < STEP / 2) even.removeLast();
		even.add(end);

		int reach = (int) Math.round(spread * 3 / STEP);
		double[] weights = new double[reach + 1];
		for (int i = 0; i <= reach; i++) weights[i] = Math.exp(-0.5 * Math.pow(i * STEP / spread, 2));
		List<Point> out = new ArrayList<>(even.size());
		double length = 0;
		for (int i = 0; i < even.size(); i++) {
			// Shrinking the reach near the ends keeps both of them exactly in place.
			int r = Math.min(reach, Math.min(i, even.size() - 1 - i));
			double x = 0;
			double y = 0;
			double z = 0;
			double total = 0;
			for (int j = -r; j <= r; j++) {
				Point p = even.get(i + j);
				double w = weights[Math.abs(j)];
				x += p.x * w;
				y += p.y * w;
				z += p.z * w;
				total += w;
			}
			Point p = new Point(x / total, y / total, z / total);
			if (i > 0) length += out.getLast().distance(p);
			out.add(p);
		}
		return new Route(route.target, out, length);
	}

	/** Smooths floor heights into gentle slopes that stay above the floor, for points STEP apart. */
	public static double[] smoothHeights(double[] floor) {
		// Ignore thin bumps such as fence posts, then start climbing before each step is reached.
		double[] clean = window(floor, 2, values -> values[values.length / 2]);
		double[] raised = window(clean, 3, values -> values[values.length - 1]);
		double[] soft = average(average(raised, 3), 3);
		for (int i = 0; i < soft.length; i++) soft[i] = Math.max(soft[i], clean[i] - 0.05);
		return soft;
	}

	private static double[] window(double[] in, int r, java.util.function.ToDoubleFunction<double[]> pick) {
		double[] out = new double[in.length];
		for (int i = 0; i < in.length; i++) {
			double[] near = Arrays.copyOfRange(in, Math.max(0, i - r), Math.min(in.length, i + r + 1));
			Arrays.sort(near);
			out[i] = pick.applyAsDouble(near);
		}
		return out;
	}

	private static double[] average(double[] in, int r) {
		return window(in, r, values -> Arrays.stream(values).average().orElse(0));
	}

	/** Evenly spaced points along the start of a route. */
	public static List<Point> trail(Route route, double spacing, double maxLength) {
		List<Point> out = new ArrayList<>();
		double walked = 0;
		double next = spacing;
		for (int i = 1; i < route.points.size() && walked < maxLength; i++) {
			Point a = route.points.get(i - 1);
			Point b = route.points.get(i);
			double length = a.distance(b);
			while (length > 0 && next <= walked + length && next <= maxLength) {
				double f = (next - walked) / length;
				out.add(new Point(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f, a.z + (b.z - a.z) * f));
				next += spacing;
			}
			walked += length;
		}
		return out;
	}
}
