package io.github.miningcomms;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import io.github.miningcomms.core.Data;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.loader.api.FabricLoader;

final class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("miningcomms.json");

	private Config() {
	}

	static Data load() {
		if (!Files.exists(FILE)) return new Data();
		try {
			Data data = GSON.fromJson(Files.readString(FILE), Data.class);
			if (data != null) {
				if (data.timings == null) data.timings = new java.util.HashMap<>();
				if (data.dailyDate == null) data.dailyDate = "";
				return data;
			}
		} catch (IOException | JsonParseException e) {
			MiningModule.LOGGER.error("Could not read {}, starting fresh", FILE, e);
			try {
				Files.copy(FILE, FILE.resolveSibling("miningcomms.broken.json"), StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException ignored) {
				// Nothing more we can do; the error above is already logged.
			}
		}
		return new Data();
	}

	static void save(Data data) {
		try {
			Path temp = FILE.resolveSibling("miningcomms.json.tmp");
			Files.writeString(temp, GSON.toJson(data));
			Files.move(temp, FILE, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			MiningModule.LOGGER.error("Could not save {}", FILE, e);
		}
	}
}
