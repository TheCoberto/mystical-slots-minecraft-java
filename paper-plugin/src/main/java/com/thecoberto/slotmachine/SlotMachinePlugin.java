package com.thecoberto.slotmachine;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Turns placed blocks into slot machines. Right-clicking one opens the slots menu. */
public final class SlotMachinePlugin extends JavaPlugin implements Listener {
	static final Component PREFIX = Component.text("[")
			.append(Component.text("Mystical Slots", NamedTextColor.GOLD))
			.append(Component.text("] "));

	private final Set<String> machines = new LinkedHashSet<>();
	private Economy economy;
	private SlotsMenu menu;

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
		machines.addAll(getConfig().getStringList("machines"));

		menu = new SlotsMenu(this, economy);
		getServer().getPluginManager().registerEvents(this, this);
		getServer().getPluginManager().registerEvents(menu, this);
	}

	Bet bet(String key) {
		String path = "bets." + key + ".";
		return new Bet(getConfig().getDouble(path + "cost"), getConfig().getDouble(path + "pair"),
				getConfig().getDouble(path + "jackpot"));
	}

	private static String key(Block block) {
		return block.getWorld().getName() + "," + block.getX() + "," + block.getY() + "," + block.getZ();
	}

	private boolean isMachine(Block block) {
		return machines.contains(key(block));
	}

	private void saveMachines() {
		getConfig().set("machines", new ArrayList<>(machines));
		saveConfig();
	}

	@EventHandler
	public void onInteract(PlayerInteractEvent event) {
		if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) return;
		Block block = event.getClickedBlock();
		if (block == null || !isMachine(block)) return;
		event.setCancelled(true);
		Player player = event.getPlayer();
		if (!player.hasPermission("slotmachine.use")) {
			player.sendMessage(PREFIX.append(Component.text("You can't use slot machines.", NamedTextColor.RED)));
			return;
		}
		menu.open(player);
	}

	@EventHandler(ignoreCancelled = true)
	public void onBreak(BlockBreakEvent event) {
		if (!isMachine(event.getBlock())) return;
		Player player = event.getPlayer();
		if (!player.hasPermission("slotmachine.admin")) {
			event.setCancelled(true);
			player.sendMessage(PREFIX.append(Component.text("You can't break a slot machine.", NamedTextColor.RED)));
			return;
		}
		machines.remove(key(event.getBlock()));
		saveMachines();
		player.sendMessage(PREFIX.append(Component.text("Slot machine removed.")));
	}

	@EventHandler(ignoreCancelled = true)
	public void onEntityExplode(EntityExplodeEvent event) {
		event.blockList().removeIf(this::isMachine);
	}

	@EventHandler(ignoreCancelled = true)
	public void onBlockExplode(BlockExplodeEvent event) {
		event.blockList().removeIf(this::isMachine);
	}

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		String sub = args.length > 0 ? args[0].toLowerCase() : "";
		if (sub.equals("list")) {
			sender.sendMessage(PREFIX.append(Component.text(machines.size() + " slot machine(s)")));
			for (String machine : machines) sender.sendMessage(Component.text(" - " + machine));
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
		String message = sub.equals("create")
				? (changed ? "That block is now a slot machine." : "That block is already a slot machine.")
				: (changed ? "Slot machine removed." : "That block isn't a slot machine.");
		player.sendMessage(PREFIX.append(Component.text(message)));
		return true;
	}

	@Override
	public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
		return args.length == 1 ? List.of("create", "remove", "list") : List.of();
	}

	record Bet(double cost, double pair, double jackpot) {
	}
}
