package dev.skyupgrade.client;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.zip.GZIPInputStream;

import binscout.AuctionData;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.skyupgrade.core.GameData;
import dev.skyupgrade.core.Route;
import dev.skyupgrade.core.SkillProfile;

/** Downloads public game data and prices, and keeps a copy on disk. Nothing about the player is sent. */
final class DataService {
	private static final String HYPIXEL = "https://api.hypixel.net/v2/";
	private static final String REPO = "https://raw.githubusercontent.com/NotEnoughUpdates/NotEnoughUpdates-REPO/master/constants/";
	private static final Duration DAY = Duration.ofDays(1);
	private static final Duration PRICE_AGE = Duration.ofMinutes(10);

	private static final HttpClient HTTP = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(15))
			.followRedirects(HttpClient.Redirect.NORMAL)
			.build();

	private static volatile GameData data;
	private static volatile Map<String, Double> used = Map.of();
	private static volatile long usedAt;
	private static volatile String status = "Loading...";
	private static volatile boolean loading;
	private static volatile long loadedAt;
	/** Goes up whenever the data or prices change, so an open menu knows to update. */
	private static volatile int version;
	private static List<SkillProfile> skills;
	private static Map<String, Route> routes;

	private DataService() {
	}

	/** The latest data, or null if it hasn't loaded yet. */
	static GameData data() {
		return data;
	}

	static int version() {
		return version;
	}

	static String status() {
		return status;
	}

	static void refresh() {
		boolean fresh = data != null && System.currentTimeMillis() - loadedAt < PRICE_AGE.toMillis();
		if (loading || fresh) return;
		loading = true;
		status = "Loading...";
		CompletableFuture.runAsync(DataService::load).whenComplete((done, error) -> {
			loading = false;
			if (error != null) {
				UpgradeModule.LOGGER.error("Could not load SkyBlock data", error);
				status = "Couldn't load SkyBlock data. Press Refresh to try again";
			}
		});
	}

	private static void load() {
		try {
			// Older versions saved prices from another website here.
			Files.deleteIfExists(cacheFile("auctions.json"));
		} catch (IOException e) {
			UpgradeModule.LOGGER.warn("Could not delete the old price file", e);
		}
		GameData next = new GameData();
		next.loadEffects(resource("effects.json"));
		List<String> missing = new ArrayList<>();

		JsonObject items = fetch("items.json", HYPIXEL + "resources/skyblock/items", DAY);
		if (items == null) throw new IllegalStateException("Hypixel's item list is unavailable");
		next.loadItems(items);

		for (String file : List.of("reforges.json", "reforgestones.json")) {
			JsonObject reforges = fetch(file, REPO + file, DAY);
			if (reforges != null) next.loadReforges(reforges);
			else missing.add("reforges");
		}
		JsonObject gems = fetch("gemstones.json", REPO + "gemstones.json", DAY);
		if (gems != null) next.loadGems(gems);
		else missing.add("gems");

		JsonObject petNumbers = fetch("petnums.json", REPO + "petnums.json", DAY);
		JsonObject petLevels = fetch("pets.json", REPO + "pets.json", DAY);
		if (petNumbers != null && petLevels != null) next.loadPets(petNumbers, petLevels);
		else missing.add("pets");
		JsonObject shards = fetch("attribute_shards.json", REPO + "attribute_shards.json", DAY);
		if (shards != null) next.loadShards(shards);
		else missing.add("attributes");
		JsonObject families = fetch("misc.json", REPO + "misc.json", DAY);
		if (families != null) next.loadAccessoryFamilies(families);
		else missing.add("accessory upgrades");

		JsonObject bazaar = fetch("bazaar.json", HYPIXEL + "skyblock/bazaar", PRICE_AGE);
		if (bazaar != null) next.loadBazaar(bazaar);
		else missing.add("bazaar prices");
		next.loadAuctions(auctions());
		data = next;
		version++;
		loadedAt = System.currentTimeMillis();
		status = missing.isEmpty() ? "" : "Missing: " + String.join(", ", missing);
	}

	/** The lowest BINs the rest of the mod keeps. Same names, so nothing has to be downloaded twice. */
	private static JsonObject auctions() {
		JsonObject json = new JsonObject();
		used = AuctionData.market();
		usedAt = System.currentTimeMillis();
		used.forEach(json::addProperty);
		return json;
	}

	/** Call now and then. The list changes every minute, but new numbers every ten are plenty. */
	static void updateAuctions() {
		Map<String, Double> latest = AuctionData.market();
		if (data == null || latest == used || !used.isEmpty() && System.currentTimeMillis() - usedAt < PRICE_AGE.toMillis()) return;
		data.loadAuctions(auctions());
		version++;
	}

	private static Path cacheFile(String name) {
		return GearStore.FOLDER.resolve("cache").resolve(name);
	}

	/** A saved file, or null if it is missing, damaged or older than the given age. No age means any. */
	private static JsonObject readCache(String name, Duration maxAge) {
		Path file = cacheFile(name);
		try {
			if (!Files.exists(file)) return null;
			long age = System.currentTimeMillis() - Files.getLastModifiedTime(file).toMillis();
			return maxAge != null && age >= maxAge.toMillis() ? null : parse(Files.readString(file));
		} catch (IOException | RuntimeException e) {
			UpgradeModule.LOGGER.warn("Ignoring damaged cache file {}", name, e);
			return null;
		}
	}

	private static void writeCache(String name, String text) throws IOException {
		Path file = cacheFile(name);
		Files.createDirectories(file.getParent());
		Files.writeString(file, text);
	}

	/** Uses the saved copy while it is new enough, or if the download fails. */
	private static JsonObject fetch(String name, String url, Duration maxAge) {
		JsonObject fresh = readCache(name, maxAge);
		if (fresh != null) return fresh;
		try {
			String body = download(url);
			JsonObject json = parse(body);
			writeCache(name, body);
			return json;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return null;
		} catch (IOException | RuntimeException e) {
			UpgradeModule.LOGGER.warn("Could not download {}", url, e);
			return readCache(name, null);
		}
	}

	private static String download(String url) throws IOException, InterruptedException {
		HttpRequest request = HttpRequest.newBuilder(URI.create(url))
				.timeout(Duration.ofSeconds(60))
				.header("User-Agent", "EverythingSkyblock")
				.header("Accept-Encoding", "gzip")
				.build();
		HttpResponse<InputStream> response = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream());
		try (InputStream body = response.body()) {
			if (response.statusCode() != 200) throw new IOException("HTTP " + response.statusCode());
			boolean zipped = response.headers().firstValue("Content-Encoding").orElse("").equalsIgnoreCase("gzip");
			try (InputStream in = zipped ? new GZIPInputStream(body) : body) {
				return new String(in.readAllBytes(), StandardCharsets.UTF_8);
			}
		}
	}

	private static JsonObject parse(String text) {
		return JsonParser.parseString(text).getAsJsonObject();
	}

	/** The skills to show. A copy at config/skyupgrade/skills.json replaces the built-in one. */
	static List<SkillProfile> skills() {
		if (skills != null) return skills;
		Path custom = GearStore.FOLDER.resolve("skills.json");
		if (Files.exists(custom)) {
			try {
				List<SkillProfile> read = parseSkills(Files.readString(custom));
				if (!read.isEmpty()) return skills = read;
			} catch (IOException | RuntimeException e) {
				UpgradeModule.LOGGER.warn("Could not read custom skills.json, using the built-in one", e);
			}
		}
		return skills = parseSkills(resource("skills.json"));
	}

	/** The progression route for a tab, or null if it has none. */
	static Route route(String skill) {
		if (routes == null) {
			routes = new HashMap<>();
			for (Route route : new Gson().fromJson(resource("routes.json"), Route[].class)) routes.put(route.skill, route);
		}
		return routes.get(skill);
	}

	private static List<SkillProfile> parseSkills(String json) {
		return List.of(new Gson().fromJson(json, SkillProfile[].class));
	}

	private static String resource(String name) {
		try (InputStream in = DataService.class.getResourceAsStream("/assets/skyupgrade/" + name)) {
			if (in == null) throw new IllegalStateException("Missing file in the mod: " + name);
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}
}
