package com.thecoberto.slotmachine;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.ThreadLocalRandom;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Slot machines: Slot Machine blocks placed from the item (/slots give), or any
 * block an admin turns into one (/slots create). Right-clicking one opens the
 * slots menu.
 */
public final class SlotMachinePlugin extends JavaPlugin implements Listener {
	static final Component PREFIX = Component.text("[")
			.append(Component.text("Mystical Slots", NamedTextColor.GOLD))
			.append(Component.text("] "));

	/** Every slot machine, as world,x,y,z. */
	private final Set<String> machines = new LinkedHashSet<>();
	/** The ones placed from a Slot Machine item: they drop the item when broken. */
	private final Set<String> placed = new LinkedHashSet<>();
	private NamespacedKey itemKey;
	private BlockSkin skin;
	private Economy economy;
	private SlotsMenu menu;
	private SlotStats stats;
	/** How likely each number 1-9 is on a reel, compared to the others. */
	private final int[] weights = new int[9];

	@Override
	public void onEnable() {
		RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
		if (rsp == null) {
			getLogger().severe("No economy plugin found through Vault. Disabling.");
			getServer().getPluginManager().disablePlugin(this);
			return;
		}
		economy = rsp.getProvider();

		saveDefaultConfig();
		migrateConfig();
		loadWeights();
		stats = new SlotStats(this);
		for (String key : BET_KEYS) {
			double returned = expectedReturn(bet(key)) * 100;
			getLogger().info(String.format("%s pays back %.1f%% on average (house keeps %.1f%%).", key, returned, 100 - returned));
			if (returned >= 100) getLogger().warning(key + " pays back more than it takes in! Lower its payouts in config.yml.");
		}
		machines.addAll(getConfig().getStringList("machines"));
		placed.addAll(getConfig().getStringList("placed-machines"));
		itemKey = new NamespacedKey(this, "slot_machine");
		skin = new BlockSkin(this);
		// Slot machines placed before skins existed (or in chunks already loaded) get one now.
		getServer().getScheduler().runTask(this, () -> {
			for (World world : getServer().getWorlds()) {
				for (Chunk chunk : world.getLoadedChunks()) {
					if (!chunk.isEntitiesLoaded()) continue;
					List<Entity> loaded = List.of(chunk.getEntities());
					addMissingSkins(chunk, loaded);
					skin.hideLabels(loaded);
				}
			}
		});
		getServer().getScheduler().runTaskTimer(this, this::updateLabels, 20L, 4L);

		menu = new SlotsMenu(this, economy);
		getServer().getPluginManager().registerEvents(this, this);
		getServer().getPluginManager().registerEvents(menu, this);
	}

	@Override
	public void onDisable() {
		if (stats != null) stats.save();
	}

	private static final List<String> BET_KEYS = List.of("low-risk", "high-roller");

	/**
	 * Config version 1 paid the jackpot for any three of a kind, with even reels. Version 2 has
	 * weighted reels (more 7s) and a separate jackpot for 7 7 7, so old bets are replaced once.
	 */
	private void migrateConfig() {
		int version = getConfig().getInt("config-version", 1);
		if (version >= 3) return;
		Configuration defaults = getConfig().getDefaults();
		if (defaults == null) return;
		if (version < 2) {
			for (String section : List.of("bets", "reels")) {
				getConfig().set(section, null);
				for (Map.Entry<String, Object> entry : defaults.getConfigurationSection(section).getValues(true).entrySet()) {
					if (!(entry.getValue() instanceof ConfigurationSection)) getConfig().set(section + "." + entry.getKey(), entry.getValue());
				}
			}
			getLogger().info("Updated the bets in config.yml to the new odds (7 7 7 jackpot).");
		}
		// Version 3: bets go to a house account.
		if (!getConfig().isSet("house-account")) getConfig().set("house-account", defaults.getString("house-account"));
		getConfig().set("config-version", 3);
		saveConfig();
	}

	// ---------- The house: an economy account that takes the bets and pays the winnings ----------

	/** The house account's name, or null when house-account is blank (bets then just disappear). */
	private String house() {
		String name = getConfig().getString("house-account", "");
		return name.isBlank() ? null : name;
	}

	/** Vault only takes a name (not a player) for an account that isn't a player's, like the house. */
	@SuppressWarnings("deprecation")
	void houseTakes(double amount) {
		String house = house();
		if (house == null || amount <= 0) return;
		if (!economy.hasAccount(house)) economy.createPlayerAccount(house);
		economy.depositPlayer(house, amount);
	}

	/** Takes a payout from the house. If the house can't cover all of it, the rest is made up so the player still gets paid. */
	@SuppressWarnings("deprecation")
	void housePays(double amount) {
		String house = house();
		if (house == null || amount <= 0 || !economy.hasAccount(house)) return;
		double take = Math.min(amount, Math.max(0, economy.getBalance(house)));
		if (take > 0) economy.withdrawPlayer(house, take);
	}

	@SuppressWarnings("deprecation")
	double houseBalance() {
		String house = house();
		return house == null || !economy.hasAccount(house) ? 0 : economy.getBalance(house);
	}

	private void loadWeights() {
		for (int n = 1; n <= 9; n++) weights[n - 1] = Math.max(0, getConfig().getInt("reels.weight." + n, 1));
		if (Arrays.stream(weights).sum() == 0) Arrays.fill(weights, 1);
	}

	/** One reel: a number from 1 to 9, picked by weight. */
	int roll() {
		int pick = ThreadLocalRandom.current().nextInt(Arrays.stream(weights).sum());
		for (int n = 0; n < 9; n++) {
			pick -= weights[n];
			if (pick < 0) return n + 1;
		}
		return 9;
	}

	/** What a spin pays: 7 7 7 the jackpot, any other three of a kind the triple, two the same the pair. */
	static double payout(Bet bet, int a, int b, int c) {
		if (a == b && b == c) return a == 7 ? bet.jackpot() : bet.triple();
		if (a == b || a == c || b == c) return bet.pair();
		return 0;
	}

	/** Average share of the bet paid back per spin. Below 1 means the house wins over time. */
	double expectedReturn(Bet bet) {
		double total = Arrays.stream(weights).sum(), sum = 0;
		for (int a = 1; a <= 9; a++)
			for (int b = 1; b <= 9; b++)
				for (int c = 1; c <= 9; c++)
					sum += weights[a - 1] * weights[b - 1] * weights[c - 1] / (total * total * total) * payout(bet, a, b, c);
		return bet.cost() == 0 ? 0 : sum / bet.cost();
	}

	/** Spins per 7 7 7, on average. */
	double jackpotOdds() {
		double p = weights[6] / (double) Arrays.stream(weights).sum();
		return p == 0 ? Double.POSITIVE_INFINITY : 1 / (p * p * p);
	}

	SlotStats stats() {
		return stats;
	}

	Bet bet(String key) {
		String path = "bets." + key + ".";
		return new Bet(getConfig().getDouble(path + "cost"), getConfig().getDouble(path + "pair"),
				getConfig().getDouble(path + "triple"), getConfig().getDouble(path + "jackpot"));
	}

	private Material blockMaterial() {
		Material material = Material.matchMaterial(getConfig().getString("block", "RED_GLAZED_TERRACOTTA"));
		return material != null && material.isBlock() && material.isItem() ? material : Material.RED_GLAZED_TERRACOTTA;
	}

	/** The Slot Machine item. Placing it makes a slot machine. */
	ItemStack slotMachineItem(int amount) {
		ItemStack stack = new ItemStack(blockMaterial(), amount);
		ItemMeta meta = stack.getItemMeta();
		meta.displayName(Component.text("Slot Machine", NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
		meta.lore(List.of(Component.text("Place it, then use it to play Mystical Slots.", NamedTextColor.GRAY)
				.decoration(TextDecoration.ITALIC, false)));
		// Picks the slot machine texture in the server resource pack. Without the pack it looks like the block.
		meta.setCustomModelData(4401);
		meta.getPersistentDataContainer().set(itemKey, PersistentDataType.BYTE, (byte) 1);
		stack.setItemMeta(meta);
		return stack;
	}

	private boolean isSlotMachineItem(ItemStack stack) {
		return stack != null && stack.hasItemMeta()
				&& stack.getItemMeta().getPersistentDataContainer().has(itemKey, PersistentDataType.BYTE);
	}

	private static String key(Block block) {
		return block.getWorld().getName() + "," + block.getX() + "," + block.getY() + "," + block.getZ();
	}

	private boolean isMachine(Block block) {
		return machines.contains(key(block));
	}

	private void saveMachines() {
		placed.retainAll(machines);
		getConfig().set("machines", new ArrayList<>(machines));
		getConfig().set("placed-machines", new ArrayList<>(placed));
		saveConfig();
	}

	@EventHandler
	public void onInteract(PlayerInteractEvent event) {
		if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
		Block block = event.getClickedBlock();
		if (block == null || !isMachine(block)) return;
		// Sneaking with a block in hand places it against the machine, like any other block.
		if (event.getPlayer().isSneaking() && event.getItem() != null && event.getItem().getType().isBlock()) return;
		event.setCancelled(true);
		Player player = event.getPlayer();
		if (!player.hasPermission("slotmachine.use")) {
			player.sendMessage(PREFIX.append(Component.text("You can't use slot machines.", NamedTextColor.RED)));
			return;
		}
		menu.open(player, key(block));
	}

	@EventHandler(ignoreCancelled = true)
	public void onPlace(BlockPlaceEvent event) {
		if (!isSlotMachineItem(event.getItemInHand())) return;
		String key = key(event.getBlockPlaced());
		machines.add(key);
		placed.add(key);
		saveMachines();
		skin.add(event.getBlockPlaced(), slotMachineItem(1), BlockSkin.facing(event.getPlayer()), LABEL);
	}

	private static final Component LABEL = Component.text("Slot Machine", NamedTextColor.GOLD);

	// ---------- Floating name, shown while looking at the machine ----------

	/** Player -> the block they're looking at (position key), and the label shown to them. */
	private final Map<UUID, String> lookedAt = new HashMap<>();
	private final Map<UUID, TextDisplay> shownLabel = new HashMap<>();

	private void updateLabels() {
		for (Player player : getServer().getOnlinePlayers()) {
			Block block = player.getTargetBlockExact(6);
			String where = block == null ? "" : key(block);
			if (where.equals(lookedAt.put(player.getUniqueId(), where))) continue; // still looking at the same block
			TextDisplay old = shownLabel.remove(player.getUniqueId());
			if (old != null && old.isValid()) player.hideEntity(this, old);
			if (block == null || !isMachine(block)) continue;
			TextDisplay label = skin.label(block);
			if (label == null) continue;
			player.showEntity(this, label);
			shownLabel.put(player.getUniqueId(), label);
		}
	}

	@EventHandler
	public void onQuit(PlayerQuitEvent event) {
		lookedAt.remove(event.getPlayer().getUniqueId());
		shownLabel.remove(event.getPlayer().getUniqueId());
	}

	@EventHandler
	public void onEntitiesLoad(EntitiesLoadEvent event) {
		addMissingSkins(event.getChunk(), event.getEntities());
		skin.hideLabels(event.getEntities());
	}

	/** Only machines placed from the item get the slot machine look; /slots create keeps the block's own. */
	private void addMissingSkins(Chunk chunk, Collection<Entity> entities) {
		String world = chunk.getWorld().getName();
		for (String key : placed) {
			if (!machines.contains(key)) continue;
			String[] p = key.split(",");
			if (p.length != 4 || !p[0].equals(world)) continue;
			int x, y, z;
			try {
				x = Integer.parseInt(p[1]);
				y = Integer.parseInt(p[2]);
				z = Integer.parseInt(p[3]);
			} catch (NumberFormatException e) {
				continue;
			}
			if (x >> 4 != chunk.getX() || z >> 4 != chunk.getZ()) continue;
			Block block = chunk.getWorld().getBlockAt(x, y, z);
			if (block.getType() == blockMaterial() && !skin.hasSkin(entities, block, true)) skin.add(block, slotMachineItem(1), 0f, LABEL);
		}
	}

	@EventHandler(ignoreCancelled = true)
	public void onBreak(BlockBreakEvent event) {
		Block block = event.getBlock();
		if (!isMachine(block)) return;
		Player player = event.getPlayer();
		String key = key(block);
		// Only admins (ops by default), or players in creative, can break slot machines.
		boolean creative = player.getGameMode() == GameMode.CREATIVE;
		if (!creative && !player.hasPermission("slotmachine.admin")) {
			event.setCancelled(true);
			player.sendMessage(PREFIX.append(Component.text("You can't break a slot machine.", NamedTextColor.RED)));
			return;
		}
		if (placed.contains(key)) {
			// Placed from the item: drops the Slot Machine back (not in creative, like any block).
			event.setDropItems(false);
			if (!creative) block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), slotMachineItem(1));
		} else {
			player.sendMessage(PREFIX.append(Component.text("Slot machine removed.")));
		}
		machines.remove(key);
		saveMachines();
		skin.remove(block);
	}

	@EventHandler(ignoreCancelled = true)
	public void onEntityExplode(EntityExplodeEvent event) {
		event.blockList().removeIf(this::isMachine);
	}

	@EventHandler(ignoreCancelled = true)
	public void onBlockExplode(BlockExplodeEvent event) {
		event.blockList().removeIf(this::isMachine);
	}

	// Pistons would move the block away from where the machine is saved.
	@EventHandler(ignoreCancelled = true)
	public void onPistonExtend(BlockPistonExtendEvent event) {
		if (event.getBlocks().stream().anyMatch(this::isMachine)) event.setCancelled(true);
	}

	@EventHandler(ignoreCancelled = true)
	public void onPistonRetract(BlockPistonRetractEvent event) {
		if (event.getBlocks().stream().anyMatch(this::isMachine)) event.setCancelled(true);
	}

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		if (command.getName().equalsIgnoreCase("slotstop")) {
			showLeaderboard(sender);
			return true;
		}
		String sub = args.length > 0 ? args[0].toLowerCase() : "";
		if (sub.equals("house")) {
			if (house() == null) {
				sender.sendMessage(PREFIX.append(Component.text("There's no house account (house-account is blank in config.yml).", NamedTextColor.RED)));
				return true;
			}
			if (args.length >= 4 && args[1].equalsIgnoreCase("pay")) {
				OfflinePlayer target = Bukkit.getOfflinePlayerIfCached(args[2]);
				double amount;
				try {
					amount = Double.parseDouble(args[3]);
				} catch (NumberFormatException e) {
					amount = -1;
				}
				if (target == null || amount <= 0) {
					sender.sendMessage(PREFIX.append(Component.text(target == null ? args[2] + " has never joined."
							: "Give an amount above 0.", NamedTextColor.RED)));
					return true;
				}
				if (houseBalance() < amount) {
					sender.sendMessage(PREFIX.append(Component.text("The house only has " + economy.format(houseBalance()) + ".", NamedTextColor.RED)));
					return true;
				}
				housePays(amount);
				economy.depositPlayer(target, amount);
				sender.sendMessage(PREFIX.append(Component.text("Paid " + economy.format(amount) + " from the house to " + target.getName() + ".")));
				if (target.getPlayer() != null) target.getPlayer().sendMessage(PREFIX.append(Component.text("You got "))
						.append(Component.text(economy.format(amount), NamedTextColor.GREEN))
						.append(Component.text(" from the house!")));
				return true;
			}
			sender.sendMessage(PREFIX.append(Component.text("The house (" + house() + ") has "))
					.append(Component.text(economy.format(houseBalance()), NamedTextColor.GREEN))
					.append(Component.text(". Pay from it with /slots house pay <player> <amount>.", NamedTextColor.GRAY)));
			return true;
		}
		if (sub.equals("list")) {
			sender.sendMessage(PREFIX.append(Component.text(machines.size() + " slot machine(s)")));
			for (String machine : machines) sender.sendMessage(Component.text(" - " + machine));
			return true;
		}
		if (sub.equals("stats")) {
			if (args.length > 1 && args[1].equalsIgnoreCase("reset")) {
				stats.reset();
				sender.sendMessage(PREFIX.append(Component.text("Slot machine stats reset.")));
				return true;
			}
			if (args.length > 1 && args[1].equalsIgnoreCase("top")) {
				List<SlotStats.PlayerTotals> players = stats.players();
				if (players.isEmpty()) {
					sender.sendMessage(PREFIX.append(Component.text("Nobody has played yet.")));
					return true;
				}
				sender.sendMessage(PREFIX.append(Component.text("Biggest losers", NamedTextColor.YELLOW)));
				players.stream().filter(p -> p.totals().profit() > 0).limit(5).forEach(p -> sendPlayerLine(sender, p));
				sender.sendMessage(PREFIX.append(Component.text("Biggest winners", NamedTextColor.YELLOW)));
				players.reversed().stream().filter(p -> p.totals().profit() < 0).limit(5).forEach(p -> sendPlayerLine(sender, p));
				return true;
			}
			if (args.length > 1 && !args[1].equalsIgnoreCase("reset")) {
				SlotStats.PlayerTotals one = stats.player(args[1]);
				if (one == null) sender.sendMessage(PREFIX.append(Component.text(args[1] + " hasn't played the slots.", NamedTextColor.RED)));
				else {
					sendStats(sender, one.name(), one.totals());
					sendPlayerLine(sender, one);
				}
				return true;
			}
			sendStats(sender, "All slot machines", stats.totals(null));
			Block block = sender instanceof Player p ? p.getTargetBlockExact(6) : null;
			if (block != null && isMachine(block)) {
				SlotStats.Totals one = stats.totals(key(block));
				if (one == null) sender.sendMessage(Component.text("The machine you're looking at hasn't been played yet.", NamedTextColor.GRAY));
				else sendStats(sender, "This machine (" + key(block) + ")", one);
			}
			for (String key : BET_KEYS)
				sender.sendMessage(Component.text(String.format("%s pays back %.1f%% on average", key,
						expectedReturn(bet(key)) * 100), NamedTextColor.GRAY));
			sender.sendMessage(Component.text(String.format("7 7 7 hits about once every %.0f spins", jackpotOdds()),
					NamedTextColor.GRAY));
			return true;
		}
		if (sub.equals("face")) {
			// Turns the slot machine you're looking at toward you, without replacing it.
			if (!(sender instanceof Player player)) {
				sender.sendMessage("Only players can do that.");
				return true;
			}
			Block block = player.getTargetBlockExact(6);
			boolean ok = block != null && isMachine(block) && placed.contains(key(block));
			if (ok) {
				float yaw = BlockSkin.facing(player);
				if (!skin.turn(block, yaw)) skin.add(block, slotMachineItem(1), yaw, LABEL);
			}
			player.sendMessage(PREFIX.append(ok ? Component.text("Turned it to face you.", NamedTextColor.GREEN)
					: Component.text("Look at a Slot Machine placed from the item first.", NamedTextColor.RED)));
			return true;
		}
		if (sub.equals("give")) {
			Player target = args.length > 1 ? Bukkit.getPlayerExact(args[1]) : sender instanceof Player p ? p : null;
			if (target == null) {
				sender.sendMessage(PREFIX.append(Component.text(args.length > 1
						? "No player called " + args[1] + " is online." : "Say who to give it to: /slots give <player>",
						NamedTextColor.RED)));
				return true;
			}
			target.getInventory().addItem(slotMachineItem(1)).values()
					.forEach(left -> target.getWorld().dropItemNaturally(target.getLocation(), left));
			sender.sendMessage(PREFIX.append(Component.text("Gave a Slot Machine to " + target.getName() + ".")));
			return true;
		}
		if (!sub.equals("create") && !sub.equals("remove")) return false;
		if (!(sender instanceof Player player)) {
			sender.sendMessage("Only players can do that.");
			return true;
		}
		Block block = player.getTargetBlockExact(6);
		if (block == null || block.getType().isAir()) {
			player.sendMessage(PREFIX.append(Component.text("Look at a block first.", NamedTextColor.RED)));
			return true;
		}
		boolean changed = sub.equals("create") ? machines.add(key(block)) : machines.remove(key(block));
		if (changed) saveMachines();
		if (changed && sub.equals("remove")) skin.remove(block);
		String message = sub.equals("create")
				? (changed ? "That block is now a slot machine." : "That block is already a slot machine.")
				: (changed ? "Slot machine removed." : "That block isn't a slot machine.");
		player.sendMessage(PREFIX.append(Component.text(message)));
		return true;
	}

	@Override
	public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
		if (command.getName().equalsIgnoreCase("slotstop")) return List.of();
		if (args.length == 1) return List.of("give", "create", "remove", "list", "face", "stats", "house");
		if (args.length == 2 && args[0].equalsIgnoreCase("house")) return List.of("pay");
		if (args.length == 3 && args[0].equalsIgnoreCase("house")) return null; // player names
		if (args.length == 2 && args[0].equalsIgnoreCase("stats")) {
			List<String> options = new ArrayList<>(List.of("top", "reset"));
			stats.players().forEach(p -> options.add(p.name()));
			return options.stream().filter(o -> o.toLowerCase().startsWith(args[1].toLowerCase())).toList();
		}
		if (args.length == 2 && args[0].equalsIgnoreCase("give")) return null; // online player names
		return List.of();
	}

	private void sendStats(CommandSender sender, String title, SlotStats.Totals t) {
		sender.sendMessage(PREFIX.append(Component.text(title, NamedTextColor.YELLOW)));
		sender.sendMessage(Component.text(" Money put in: ").append(Component.text(economy.format(t.moneyIn()), NamedTextColor.GREEN)));
		sender.sendMessage(Component.text(" Paid out: ").append(Component.text(economy.format(t.paidOut()), NamedTextColor.RED)));
		sender.sendMessage(Component.text(" House profit: ")
				.append(Component.text(economy.format(t.profit()), t.profit() >= 0 ? NamedTextColor.GREEN : NamedTextColor.RED))
				.append(Component.text(String.format(" (%.1f%% paid back)", t.returned()), NamedTextColor.GRAY)));
		sender.sendMessage(Component.text(String.format(" %,d spins: %,d pairs, %,d triples, %,d jackpots",
				t.spins(), t.pairs(), t.triples(), t.jackpots()), NamedTextColor.GRAY));
	}

	/** The leaderboard anyone can see: /slotstop, or the book in the slots menu. */
	void showLeaderboard(CommandSender sender) {
		List<SlotStats.PlayerTotals> players = stats.players();
		sender.sendMessage(PREFIX.append(Component.text("Leaderboard", NamedTextColor.YELLOW)));
		if (house() != null) sender.sendMessage(Component.text(" The house has ")
				.append(Component.text(economy.format(houseBalance()), NamedTextColor.GOLD))
				.append(Component.text(". Can you take it?", NamedTextColor.GRAY)));
		sender.sendMessage(Component.text(" Biggest winners", NamedTextColor.GREEN));
		List<SlotStats.PlayerTotals> winners = players.reversed().stream().filter(p -> p.totals().profit() < 0).limit(5).toList();
		if (winners.isEmpty()) sender.sendMessage(Component.text("  Nobody yet. Be the first!", NamedTextColor.GRAY));
		winners.forEach(p -> sendPlayerLine(sender, p));
		sender.sendMessage(Component.text(" Biggest losers", NamedTextColor.RED));
		List<SlotStats.PlayerTotals> losers = players.stream().filter(p -> p.totals().profit() > 0).limit(5).toList();
		if (losers.isEmpty()) sender.sendMessage(Component.text("  Nobody yet.", NamedTextColor.GRAY));
		losers.forEach(p -> sendPlayerLine(sender, p));
		if (sender instanceof Player player) {
			SlotStats.PlayerTotals me = stats.player(player.getUniqueId());
			if (me != null) {
				sender.sendMessage(Component.text(" You", NamedTextColor.YELLOW));
				sendPlayerLine(sender, me);
			}
		}
	}

	/** "Name: lost 1,200 (put in 5,000, won back 3,800)". */
	void sendPlayerLine(CommandSender sender, SlotStats.PlayerTotals p) {
		double net = p.totals().profit();
		sender.sendMessage(Component.text(" " + p.name() + ": ")
				.append(net >= 0 ? Component.text("lost " + economy.format(net), NamedTextColor.RED)
						: Component.text("won " + economy.format(-net), NamedTextColor.GREEN))
				.append(Component.text(" (put in " + economy.format(p.totals().moneyIn()) + ", got back "
						+ economy.format(p.totals().paidOut()) + ", " + p.totals().spins() + " spins)", NamedTextColor.GRAY)));
	}

	record Bet(double cost, double pair, double triple, double jackpot) {
	}
}
