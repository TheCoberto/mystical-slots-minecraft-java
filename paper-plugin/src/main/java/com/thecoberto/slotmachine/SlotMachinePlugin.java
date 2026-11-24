package com.thecoberto.slotmachine;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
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

import java.util.ArrayList;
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

	Bet bet(String key) {
		String path = "bets." + key + ".";
		return new Bet(getConfig().getDouble(path + "cost"), getConfig().getDouble(path + "pair"),
				getConfig().getDouble(path + "jackpot"));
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
		menu.open(player);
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
		String sub = args.length > 0 ? args[0].toLowerCase() : "";
		if (sub.equals("list")) {
			sender.sendMessage(PREFIX.append(Component.text(machines.size() + " slot machine(s)")));
			for (String machine : machines) sender.sendMessage(Component.text(" - " + machine));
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
		if (args.length == 1) return List.of("give", "create", "remove", "list", "face");
		if (args.length == 2 && args[0].equalsIgnoreCase("give")) return null; // online player names
		return List.of();
	}

	record Bet(double cost, double pair, double jackpot) {
	}
}
