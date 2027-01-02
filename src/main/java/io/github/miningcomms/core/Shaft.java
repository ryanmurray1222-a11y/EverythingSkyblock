package io.github.miningcomms.core;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A kind of Glacite Mineshaft, read from its code in the sidebar, such as RUBY_C. */
public record Shaft(String name, String detail, int color) {
	private enum Kind {
		TOPA("Topaz", 0xFFFFE04A), SAPP("Sapphire", 0xFF4F8CFF), AMET("Amethyst", 0xFFB45CFF), AMBE("Amber", 0xFFFFA52E),
		JADE("Jade", 0xFF4FE07A), RUBY("Ruby", 0xFFFF4B4B), JASP("Jasper", 0xFFFF6BD6), OPAL("Opal", 0xFFF5F7FF),
		// Real onyx is black, which could not be read in a dark mineshaft.
		ONYX("Onyx", 0xFF9A8FB0),
		AQUA("Aquamarine", 0xFF35C8FF), CITR("Citrine", 0xFFE0B23C), PERI("Peridot", 0xFF9BD93C),
		TITA("Titanium", 0xFFDDE3EA), UMBE("Umber", 0xFFE0935A), TUNG("Tungsten", 0xFFA9B0BD),
		FAIR("Fairy", 0xFFFF9BE8), LITT("Littlefoot's Den", 0xFF7FE9F0);

		final String title;
		final int color;

		Kind(String title, int color) {
			this.title = title;
			this.color = color;
		}
	}

	private static final Pattern CODE = Pattern.compile("(TOPA|SAPP|AMET|AMBE|JADE|RUBY|JASP|OPAL|ONYX|AQUA|CITR|PERI|TITA|UMBE|TUNG|FAIR|LITT)_([12CL])");

	/** @return the shaft named in the sidebar, or null if the code is not there (yet) */
	public static Shaft fromSidebar(List<String> lines) {
		for (String line : lines) {
			Matcher code = CODE.matcher(Tracker.strip(line));
			if (!code.find()) continue;
			Kind kind = Kind.valueOf(code.group(1));
			String detail = switch (kind) {
				case FAIR -> "Vanguard Corpse and a Fairy Soul inside";
				case LITT -> "Littlefoot is here";
				default -> code.group(2).equals("C") ? "Gemstone Crystal inside" : "";
			};
			return new Shaft(kind == Kind.LITT ? kind.title : kind.title + " Mineshaft", detail, kind.color);
		}
		return null;
	}
}
