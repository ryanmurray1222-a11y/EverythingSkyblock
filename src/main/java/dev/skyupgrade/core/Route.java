package dev.skyupgrade.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A path from first gear to endgame for one tab, checked against what the player owns. Loaded from routes.json. */
public final class Route {
	private static final String PET = "PET:";

	/** The tab it belongs to. */
	public String skill = "";
	public List<Stage> stages = new ArrayList<>();
	/** How to get better results with the gear you have. */
	public List<String> tips = new ArrayList<>();

	public static final class Stage {
		public String name = "";
		public String need = "";
		public List<Step> steps = new ArrayList<>();
	}

	public static final class Step {
		/** Empty to use the item's own name. */
		public String name = "";
		/** Later steps in the same slot replace this one. */
		public String slot = "";
		/** Any one of these, or all of them for a set. Pets are written like "PET:ENDER_DRAGON;4". */
		public List<String> ids = new ArrayList<>();
		public boolean all;
		public String note = "";
	}

	public enum Status { OWNED, REPLACED, NEXT, LATER, SKIP, INFO }

	/** One line to show. Headings have no status. */
	public record Row(String title, String detail, Status status, double cost) {
		public boolean heading() {
			return status == null;
		}
	}

	public List<Row> rows(GameData data, Player player) {
		Set<String> owned = new HashSet<>();
		for (OwnedItem item : player.items) {
			if (item.pet == null) {
				owned.add(item.id.replaceFirst("^STARRED_", ""));
				continue;
			}
			// A pet counts as every rarity up to its own.
			int rarity = GameData.RARITIES.indexOf(Advisor.petRarity(item));
			for (int i = 0; i <= rarity; i++) owned.add(PET + item.pet.type + ";" + i);
		}

		List<Step> steps = stages.stream().flatMap(stage -> stage.steps.stream()).toList();
		List<Row> rows = new ArrayList<>();
		Set<String> nextGiven = new HashSet<>();
		int index = 0;
		for (Stage stage : stages) {
			rows.add(new Row(stage.name, stage.need, null, Double.NaN));
			for (Step step : stage.steps) {
				index++;
				boolean later = steps.subList(index, steps.size()).stream()
						.anyMatch(other -> !step.slot.isEmpty() && other.slot.equals(step.slot) && has(other, owned));
				boolean skip = steps.subList(index, steps.size()).stream()
						.anyMatch(other -> !step.slot.isEmpty() && other.slot.equals(step.slot) && canBuy(other, data, player));
				Status status = has(step, owned) ? Status.OWNED : later ? Status.REPLACED : skip ? Status.SKIP
						: nextGiven.add(step.slot.isEmpty() ? step.ids.toString() : step.slot) ? Status.NEXT : Status.LATER;
				rows.add(row(step, status, data, owned));
			}
		}
		if (!tips.isEmpty()) rows.add(new Row("Tips", "", null, Double.NaN));
		tips.forEach(tip -> rows.add(new Row(tip, "", Status.INFO, Double.NaN)));
		return rows;
	}

	private static boolean has(Step step, Set<String> owned) {
		return step.all ? owned.containsAll(step.ids) : step.ids.stream().anyMatch(owned::contains);
	}

	/** Whether the player meets every requirement, so there is no point in buying anything weaker first. */
	private static boolean canBuy(Step step, GameData data, Player player) {
		return step.ids.stream().map(data.items::get).allMatch(item -> item != null && !item.requirements().isEmpty()
				&& !Double.isNaN(data.price(item.id()))
				&& item.requirements().stream().allMatch(need -> need.check(player.levels) == Requirement.State.MET));
	}

	private static Row row(Step step, Status status, GameData data, Set<String> owned) {
		String title = step.name;
		if (title.isEmpty()) title = String.join(" or ", step.ids.stream().map(id -> name(id, data)).distinct().toList());
		List<String> missing = step.ids.stream().filter(id -> !owned.contains(id)).toList();
		if (step.all && missing.size() < step.ids.size() && !missing.isEmpty()) {
			title += " (" + (step.ids.size() - missing.size()) + "/" + step.ids.size() + ")";
		}
		double cost = step.all ? missing.stream().mapToDouble(id -> price(id, data)).sum()
				: step.ids.stream().mapToDouble(id -> price(id, data)).filter(price -> !Double.isNaN(price)).min().orElse(Double.NaN);
		List<String> details = new ArrayList<>();
		if (!step.note.isEmpty()) details.add(step.note);
		if (status == Status.NEXT || status == Status.LATER) {
			step.ids.stream().map(data.items::get).filter(item -> item != null).findFirst().ifPresent(item ->
					item.requirements().stream().map(Requirement::text).distinct().limit(2).forEach(details::add));
		}
		return new Row(title, String.join(". ", details), status, cost);
	}

	private static String name(String id, GameData data) {
		if (id.startsWith(PET)) {
			String[] parts = id.substring(PET.length()).split(";");
			return GameData.RARITIES.get(Integer.parseInt(parts[1])).equals("COMMON") ? Requirement.pretty(parts[0]) + " pet"
					: Advisor.petName(parts[0], GameData.RARITIES.get(Integer.parseInt(parts[1]))) + " pet";
		}
		return data.itemName(id);
	}

	private static double price(String id, GameData data) {
		if (!id.startsWith(PET)) return data.price(id);
		String key = id.substring(PET.length());
		double leveled = data.price(key + "+" + data.maxPetLevel(key.split(";")[0]));
		return Double.isNaN(leveled) ? data.price(key) : leveled;
	}
}
