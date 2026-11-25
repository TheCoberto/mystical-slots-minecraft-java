package com.thecoberto.slotmachine;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Money that went into and came out of the slot machines, in total, per machine and per player.
 * Kept in stats.yml and saved every minute (and on shutdown) when something changed.
 */
final class SlotStats {
	enum Outcome { LOSS, PAIR, TRIPLE, JACKPOT }

	private final SlotMachinePlugin plugin;
	private final File file;
	private final YamlConfiguration data;
	private boolean dirty;

	SlotStats(SlotMachinePlugin plugin) {
		this.plugin = plugin;
		this.file = new File(plugin.getDataFolder(), "stats.yml");
		this.data = YamlConfiguration.loadConfiguration(file);
		plugin.getServer().getScheduler().runTaskTimer(plugin, this::save, 1200L, 1200L);
	}

	/** World,x,y,z -> a YAML-safe section name (dots would split the path). */
	private static String section(String machine) {
		return "machines." + machine.replace('.', '_');
	}

	void record(String machine, UUID player, String playerName, double in, double out, Outcome outcome) {
		add("total", in, out, outcome);
		if (machine != null) add(section(machine), in, out, outcome);
		add("players." + player, in, out, outcome);
		data.set("players." + player + ".name", playerName);
		dirty = true;
	}

	/** One player's totals, found by name (any case). Null if they've never played. */
	PlayerTotals player(String name) {
		ConfigurationSection players = data.getConfigurationSection("players");
		if (players == null) return null;
		for (String id : players.getKeys(false)) {
			if (name.equalsIgnoreCase(players.getString(id + ".name"))) return playerTotals(players, id);
		}
		return null;
	}

	/** One player's totals. Null if they've never played. */
	PlayerTotals player(UUID id) {
		ConfigurationSection players = data.getConfigurationSection("players");
		return players == null || !players.isConfigurationSection(id.toString()) ? null : playerTotals(players, id.toString());
	}

	/** Every player who has played, biggest losers first. */
	List<PlayerTotals> players() {
		ConfigurationSection players = data.getConfigurationSection("players");
		if (players == null) return List.of();
		List<PlayerTotals> list = new ArrayList<>();
		for (String id : players.getKeys(false)) list.add(playerTotals(players, id));
		list.sort(Comparator.comparingDouble((PlayerTotals p) -> p.totals().profit()).reversed());
		return list;
	}

	private static PlayerTotals playerTotals(ConfigurationSection players, String id) {
		ConfigurationSection s = players.getConfigurationSection(id);
		return new PlayerTotals(s.getString("name", id), new Totals(s.getDouble("money-in"), s.getDouble("paid-out"),
				s.getLong("spins"), s.getLong("pairs"), s.getLong("triples"), s.getLong("jackpots")));
	}

	/** totals().profit() is what the house made from them: positive means they lost money. */
	record PlayerTotals(String name, Totals totals) {
	}

	private void add(String path, double in, double out, Outcome outcome) {
		data.set(path + ".money-in", data.getDouble(path + ".money-in") + in);
		data.set(path + ".paid-out", data.getDouble(path + ".paid-out") + out);
		data.set(path + ".spins", data.getLong(path + ".spins") + 1);
		if (outcome != Outcome.LOSS) {
			String key = path + "." + outcome.name().toLowerCase() + "s";
			data.set(key, data.getLong(key) + 1);
		}
	}

	/** Totals, or one machine's when machine isn't null. Null when that machine has never been played. */
	Totals totals(String machine) {
		ConfigurationSection s = data.getConfigurationSection(machine == null ? "total" : section(machine));
		if (s == null) return machine == null ? new Totals(0, 0, 0, 0, 0, 0) : null;
		return new Totals(s.getDouble("money-in"), s.getDouble("paid-out"), s.getLong("spins"),
				s.getLong("pairs"), s.getLong("triples"), s.getLong("jackpots"));
	}

	void reset() {
		for (String key : data.getKeys(false)) data.set(key, null);
		dirty = true;
		save();
	}

	void save() {
		if (!dirty) return;
		try {
			data.save(file);
			dirty = false;
		} catch (IOException e) {
			plugin.getLogger().warning("Couldn't save stats.yml: " + e.getMessage());
		}
	}

	record Totals(double moneyIn, double paidOut, long spins, long pairs, long triples, long jackpots) {
		double profit() {
			return moneyIn - paidOut;
		}

		/** Percent of the money put in that went back to players. */
		double returned() {
			return moneyIn == 0 ? 0 : paidOut / moneyIn * 100;
		}
	}
}
