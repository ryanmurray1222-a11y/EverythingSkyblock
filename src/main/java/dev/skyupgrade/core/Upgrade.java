package dev.skyupgrade.core;

import java.util.List;

/**
 * One suggestion.
 *
 * @param kind   what sort of upgrade this is, used for filtering
 * @param group  suggestions in the same group replace each other, so only the best few are shown
 * @param gain   how much better the setup gets, where 0.05 is 5%
 * @param cost   coins, or NaN if there is no market price
 * @param change the stats that change
 * @param buy    item id to look up when it's clicked, "name:..." for something with only a name, or empty
 */
public record Upgrade(Kind kind, String group, int groupLimit, String title, String detail, double gain, double cost,
		Stats change, List<Requirement> requirements, String buy) {
	public enum Kind { GEAR, PET, ATTRIBUTE, ACCESSORY }

	public boolean hasPrice() {
		return !Double.isNaN(cost);
	}

	/** Percent gained per million coins. Very cheap things count as 100k, or pocket change would always win. */
	public double value() {
		return hasPrice() ? gain * 100 / (Math.max(cost, 100_000) / 1_000_000) : 0;
	}
}
