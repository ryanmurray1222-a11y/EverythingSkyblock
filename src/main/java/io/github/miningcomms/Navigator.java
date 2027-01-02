package io.github.miningcomms;

import io.github.miningcomms.core.Places;
import io.github.miningcomms.core.Routes;
import io.github.miningcomms.core.Routes.Point;
import io.github.miningcomms.core.Terrain;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Holds the current route, keeps it matched to where the player is, and lays the line on the ground. */
final class Navigator {
	private static final double ARRIVE_DISTANCE = 5;
	/** NPCs and exact coordinates need to be closer than a whole vein does. */
	private static final double ARRIVE_AT_SPOT = 3.5;
	/** How long a trip waits for the player to reach the right island. */
	private static final long WAIT_MILLIS = 15 * 60_000;
	static final String MINES = "DWARVEN_MINES";
	/** How many of the nearest spots to compare by walking distance. */
	private static final int MAX_COMPARED = 5;

	/** A trip to one exact spot. The island is an id from islands.json, or the tab list name of one without a map. */
	record Trip(String label, Point goal, String island, boolean resource) {
	}

	/** Further from the route than this means the player has left it. */
	private static final double OFF_ROUTE_DISTANCE = 6;
	private static final int REROUTE_COOLDOWN_TICKS = 10;
	/** How long to wait for a falling or teleporting player to land before rerouting anyway. */
	private static final int LANDING_TICKS = 20;
	/** 64 blocks. */
	private static final int LINE_POINTS = (int) (64 / Routes.STEP);
	private static final int LINE_PADDING = 10;
	/** Measured beyond the end of the line, so it can move forward without measuring every tick. */
	private static final int SCAN_AHEAD = 48;
	private static final int SCAN_TICKS = 10;
	private static final int MAX_DETOURS_PER_SCAN = 4;
	private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};

	private final Map<String, Routes> maps = new HashMap<>();
	private final Places places;
	/** The island the player is on, in the same form as in a trip. */
	private String island = "";
	private Trip trip;
	private List<Trip> waiting = List.of();
	private long waitingSince;
	/** Spots already offered for the same name, so asking again gives the next one. */
	private final Set<Point> visited = new HashSet<>();
	private final Set<Integer> skipped = new HashSet<>();
	private String commission;
	private Routes.Destination destination;
	/** The full route as planned. Only replaced when the player leaves it. */
	private Routes.Route route;
	/** The part still ahead of the player. */
	private Routes.Route rest;
	/** Length of the whole trip, kept through reroutes so the percentage does not start over. */
	private double tripLength;
	private double[] floors = new double[0];
	/** Where obstacles have been found on this route. */
	private final List<Point> detours = new ArrayList<>();
	private List<Point> line = List.of();
	private int lineStart;
	private int ticks;
	private int lastReroute;
	private int offRouteTicks;
	private int hiddenChecks;

	Navigator() {
		try (Reader npcs = open("npcs.json"); Reader islands = open("islands.json")) {
			if (npcs == null || islands == null) throw new IOException("the NPC list is missing from the jar");
			places = new Places(npcs, islands);
		} catch (IOException e) {
			throw new IllegalStateException("Could not load the NPC list", e);
		}
	}

	private static Reader open(String file) {
		InputStream in = Navigator.class.getResourceAsStream("/miningcomms/" + file);
		return in == null ? null : new InputStreamReader(in, StandardCharsets.UTF_8);
	}

	/** Maps are read the first time they are needed. Islands without one get straight lines. */
	private Routes map(String id) {
		return maps.computeIfAbsent(id, key -> {
			String file = key.equals(MINES) ? "routes.json" : "maps/" + key + ".json";
			if (places.island(key) == null) return Routes.empty();
			try (Reader reader = open(file)) {
				return reader == null ? Routes.empty() : new Routes(reader);
			} catch (IOException e) {
				MiningModule.LOGGER.error("Could not load the map {}", file, e);
				return Routes.empty();
			}
		});
	}

	Places places() {
		return places;
	}

	String island() {
		return island;
	}

	/** @param tabName the area from the tab list, empty while it is still loading */
	void setIsland(String tabName) {
		Places.Island known = places.islandNamed(tabName);
		island = known == null ? tabName : known.id();
	}

	/** Starts a trip to an NPC or resource, here or on another island once the player gets there. */
	String goToSpot(List<Places.Spot> spots, LocalPlayer player) {
		String name = spots.getFirst().name();
		List<Places.Spot> here = spots.stream().filter(spot -> spot.island().equals(island)).toList();
		if (here.isEmpty()) {
			stop();
			waiting = spots.stream().map(spot -> new Trip(spot.name(), spot.at(), spot.island(), spot.resource())).toList();
			waitingSince = System.currentTimeMillis();
			List<String> where = spots.stream().map(Places.Spot::island).distinct().map(id -> {
				Places.Island there = places.island(id);
				return there.title() + (there.warp().isEmpty() ? "" : " (" + there.warp() + ")");
			}).toList();
			return name + " is in " + String.join(" or ", where) + ". The route starts when you get there.";
		}
		boolean resource = spots.getFirst().resource();
		boolean again = trip != null && trip.label().equals(name);
		if (!again) visited.clear();
		Point goal = closest(here, player);
		if (goal == null) {
			visited.clear();
			goal = closest(here, player);
		}
		Set<Point> keep = new HashSet<>(visited);
		keep.add(goal);
		String message = begin(new Trip(name, goal, island, resource), player);
		visited.addAll(keep);
		return here.size() > 1 ? message + " Run it again for the next spot." : message;
	}

	/** The spot with the shortest walk that has not been offered yet, or null if all of them have. */
	private Point closest(List<Places.Spot> spots, LocalPlayer player) {
		Point me = position(player);
		// A vein right beside one already offered is not really a different place.
		List<Point> left = spots.stream()
				.filter(spot -> visited.stream().noneMatch(v -> v.distance(spot.at()) < (spot.resource() ? 10 : 0.1)))
				.map(Places.Spot::at).sorted((a, b) -> Double.compare(a.distance(me), b.distance(me))).limit(MAX_COMPARED).toList();
		Point best = null;
		double shortest = Double.MAX_VALUE;
		for (Point at : left) {
			double length = left.size() == 1 ? 0 : map(island).findPoint(me, at, p -> canSee(player, p)).length();
			if (length < shortest) {
				shortest = length;
				best = at;
			}
		}
		return best;
	}

	/** Starts a trip to coordinates on this island. A height of NaN means the player did not give one. */
	String goToPoint(Point typed, LocalPlayer player) {
		double y = Double.isNaN(typed.y()) ? map(island).heightNear(typed.x(), typed.z(), player.getY()) : typed.y();
		String label = (int) Math.floor(typed.x()) + ", " + Math.round(y) + ", " + (int) Math.floor(typed.z());
		return begin(new Trip(label, new Point(typed.x(), y, typed.z()), island, false), player);
	}

	private String begin(Trip to, LocalPlayer player) {
		stop();
		trip = to;
		setRoute(plan(player));
		tripLength = route.length();
		return "Route to " + to.label() + ": " + Math.round(route.length()) + " blocks.";
	}

	private Routes.Route plan(LocalPlayer player) {
		Point here = position(player);
		if (trip != null) return map(trip.island()).findPoint(here, trip.goal(), p -> canSee(player, p));
		return map(MINES).findTo(here, route.target(), p -> canSee(player, p));
	}

	/** Changing server ends the route, but a trip picks up again if the player is still on, or returns to, its island. */
	void onWorldChange() {
		List<Trip> resume = trip != null ? List.of(trip) : waiting;
		long since = trip != null ? System.currentTimeMillis() : waitingSince;
		stop();
		waiting = resume;
		waitingSince = since;
		island = "";
	}

	private String startWaiting(LocalPlayer player) {
		if (waiting.isEmpty()) return null;
		if (System.currentTimeMillis() - waitingSince > WAIT_MILLIS) {
			waiting = List.of();
			return null;
		}
		// Right after arriving the player can still be falling into place.
		if (!player.onGround()) return null;
		Point me = position(player);
		Trip next = waiting.stream().filter(t -> t.island().equals(island))
				.min((a, b) -> Double.compare(a.goal().distance(me), b.goal().distance(me))).orElse(null);
		return next == null ? null : begin(next, player);
	}

	/** Starts a route. Asking for the same commission again moves on to the next closest place. */
	String start(String name, Routes.Destination to, LocalPlayer player) {
		trip = null;
		waiting = List.of();
		if (name.equals(commission) && route != null) {
			skipped.add(route.target());
		} else {
			skipped.clear();
		}
		Routes.Route found = map(MINES).find(position(player), to, skipped, p -> canSee(player, p));
		if (found == null && !skipped.isEmpty()) {
			// Been through them all, so start again from the closest.
			skipped.clear();
			found = map(MINES).find(position(player), to, skipped, p -> canSee(player, p));
		}
		if (found == null) {
			stop();
			return "I couldn't find a route to " + to.label() + ".";
		}
		commission = name;
		destination = to;
		setRoute(found);
		tripLength = route.length();
		String message = "Route to " + to.label() + ": " + Math.round(found.length()) + " blocks.";
		if (player.getZ() < 160 && found.points().getLast().z() > 200) message += " /warp base may be faster if you have it unlocked.";
		return message;
	}

	void stop() {
		commission = null;
		destination = null;
		route = null;
		rest = null;
		line = List.of();
		skipped.clear();
		trip = null;
		waiting = List.of();
		visited.clear();
	}

	boolean isActive() {
		return route != null;
	}

	/** Points along the ground to draw the line through, nearest first. */
	List<Point> line() {
		return line;
	}

	/** How many points along the whole route the line starts. */
	int lineStart() {
		return lineStart;
	}

	Point target() {
		return route.points().getLast();
	}

	/** Ends the route if it was for this commission, which has just been completed. */
	void onCompleted(String name) {
		if (commission != null && commission.equalsIgnoreCase(name)) stop();
	}

	private void setRoute(Routes.Route newRoute) {
		route = Routes.curve(newRoute);
		rest = route;
		floors = Terrain.unknown(route);
		detours.clear();
		line = List.of();
		lastReroute = ticks;
		offRouteTicks = 0;
		hiddenChecks = 0;
	}

	/** @return a message to show the player, or null. */
	String tick(Minecraft client) {
		LocalPlayer player = client.player;
		if (player == null || client.level == null) return null;
		if (route == null) return startWaiting(player);
		ticks++;
		Point here = position(player);
		if (here.distance(target()) < (trip == null || trip.resource() ? ARRIVE_DISTANCE : ARRIVE_AT_SPOT)) {
			String label = label();
			stop();
			return "You've arrived: " + label + ".";
		}

		Routes.Progress progress = Routes.follow(route, here);
		rest = progress.rest();
		if (needsReroute(player, progress)) {
			Routes.Route updated = plan(player);
			if (updated != null) {
				setRoute(updated);
				progress = Routes.follow(route, here);
				rest = progress.rest();
			} else {
				lastReroute = ticks;
			}
		}
		// Ending up further away than the start makes the trip longer, rather than going below 0%.
		tripLength = Math.max(tripLength, rest.length());
		if (ticks % SCAN_TICKS == 0 || !isMeasured(progress.index())) {
			fitToTerrain(client.level, player);
			progress = Routes.follow(route, here);
			rest = progress.rest();
			// A detour next to the player can move them to a part that was not measured.
			if (!isMeasured(progress.index())) return null;
		}
		line = lineFrom(progress.index());
		lineStart = progress.index();
		return null;
	}

	private boolean needsReroute(LocalPlayer player, Routes.Progress progress) {
		// Close to the route but with a wall in between is still the wrong side.
		if (ticks % 20 == 0) hiddenChecks = canSee(player, progress.closest()) ? 0 : hiddenChecks + 1;
		boolean lost = progress.offBy() > OFF_ROUTE_DISTANCE || hiddenChecks >= 2;
		if (!lost) {
			offRouteTicks = 0;
			return false;
		}
		offRouteTicks++;
		if (ticks - lastReroute < REROUTE_COOLDOWN_TICKS) return false;
		// Mid-air positions give bad routes, so wait for the landing.
		return player.onGround() || offRouteTicks > LANDING_TICKS;
	}

	private static boolean canSee(LocalPlayer player, Point point) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) return true;
		Vec3 to = new Vec3(point.x(), point.y() + 1.2, point.z());
		return level.clip(new ClipContext(player.getEyePosition(), to, ClipContext.Block.COLLIDER,
				ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
	}

	/** Measures the floor along the next stretch of the route, and bends it around anything in the way. */
	private void fitToTerrain(ClientLevel level, LocalPlayer player) {
		Terrain.Ground ground = (x, y, z) -> probe(level, player, x, y, z);
		for (int tries = 0; tries < MAX_DETOURS_PER_SCAN; tries++) {
			int from = Routes.follow(route, position(player)).index();
			int start = Math.max(0, from - LINE_PADDING);
			int end = Math.min(route.points().size(), from + LINE_POINTS + LINE_PADDING + SCAN_AHEAD);
			boolean[] blocked = Terrain.walk(route.points(), floors, start, end, ground);
			route = Terrain.settle(route, floors, blocked, start, end);

			Routes.Route better = null;
			int search = from;
			while (better == null) {
				int first = Terrain.firstBlocked(blocked, search, end);
				if (first < 0) return;
				Point at = route.points().get(first);
				// Each obstacle gets a couple of chances, so a spot with no way around is not searched forever.
				if (detours.stream().filter(p -> p.distance(at) < 3).count() < 2) {
					detours.add(at);
					better = Terrain.avoid(route, floors, blocked, search, end, ground);
				}
				if (better == null) {
					search = first;
					while (search < end && blocked[search]) search++;
				}
			}
			route = better;
			floors = Terrain.unknown(route);
		}
		// The last detour still needs its heights.
		int from = Routes.follow(route, position(player)).index();
		int start = Math.max(0, from - LINE_PADDING);
		int end = Math.min(route.points().size(), from + LINE_POINTS + LINE_PADDING + SCAN_AHEAD);
		boolean[] blocked = Terrain.walk(route.points(), floors, start, end, ground);
		route = Terrain.settle(route, floors, blocked, start, end);
	}

	/** One look straight down from head height: finds the floor, or that something solid is in the way. */
	private static double probe(ClientLevel level, LocalPlayer player, double x, double y, double z) {
		BlockHitResult hit = level.clip(new ClipContext(new Vec3(x, y + 1.7, z), new Vec3(x, y - 4, z),
				ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (hit.getType() == HitResult.Type.MISS) return Terrain.NO_FLOOR;
		double height = hit.getLocation().y;
		return height > y + 1.2 ? Terrain.BLOCKED : height;
	}

	/** The part of the line ahead of the player, with smooth heights. */
	private List<Point> lineFrom(int from) {
		List<Point> points = route.points();
		// Look a little past both ends so the heights there are smooth as well.
		int start = Math.max(0, from - LINE_PADDING);
		int end = Math.min(points.size(), from + LINE_POINTS + LINE_PADDING);
		double[] smooth = Routes.smoothHeights(Arrays.copyOfRange(floors, start, end));
		List<Point> out = new ArrayList<>();
		for (int i = from; i < Math.min(end, from + LINE_POINTS); i++) {
			out.add(new Point(points.get(i).x(), smooth[i - start], points.get(i).z()));
		}
		return out;
	}

	private boolean isMeasured(int from) {
		int end = Math.min(floors.length, from + LINE_POINTS + LINE_PADDING);
		for (int i = Math.max(0, from - LINE_PADDING); i < end; i++) {
			if (Double.isNaN(floors[i])) return false;
		}
		return true;
	}

	/** How much of the trip is done, from 0 to 1. */
	double progress() {
		return tripLength <= 0 ? 0 : Math.clamp(1 - rest.length() / tripLength, 0.0, 1.0);
	}

	String label() {
		return trip != null ? trip.label() : destination.label();
	}

	/** An arrow relative to where the player is looking, and the walking distance left. */
	String direction(LocalPlayer player) {
		List<Point> ahead = Routes.trail(rest, 6, 6);
		Point aim = ahead.isEmpty() ? target() : ahead.getFirst();
		double dx = aim.x() - player.getX();
		double dz = aim.z() - player.getZ();
		double bearing = Math.toDegrees(Math.atan2(-dx, dz)) - player.getYRot();
		int index = Math.floorMod(Math.round((float) (bearing / 45)), 8);
		return ARROWS[index] + " " + Math.round(rest.length()) + "m";
	}

	/** The map that commissions are on. */
	Routes mines() {
		return map(MINES);
	}

	static Point position(LocalPlayer player) {
		return new Point(player.getX(), player.getY(), player.getZ());
	}
}
