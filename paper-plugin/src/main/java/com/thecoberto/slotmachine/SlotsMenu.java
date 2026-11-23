package com.thecoberto.slotmachine;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** The one-row slots menu: gold ingot = Low Risk, diamond = High Roller, emerald = balance. */
final class SlotsMenu implements Listener {
	private static final int LOW_RISK_SLOT = 2;
	private static final int BALANCE_SLOT = 4;
	private static final int HIGH_ROLLER_SLOT = 6;

	private final SlotMachinePlugin plugin;
	private final Economy economy;

	SlotsMenu(SlotMachinePlugin plugin, Economy economy) {
		this.plugin = plugin;
		this.economy = economy;
	}

	private static final class Holder implements InventoryHolder {
		Inventory inventory;

		@Override
		public Inventory getInventory() {
			return inventory;
		}
	}

	void open(Player player) {
		Holder holder = new Holder();
		Inventory inventory = Bukkit.createInventory(holder, 9, Component.text("Mystical Slots"));
		holder.inventory = inventory;
		fill(inventory, player);
		player.openInventory(inventory);
	}

	private void fill(Inventory inventory, Player player) {
		inventory.setItem(LOW_RISK_SLOT, betItem(Material.GOLD_INGOT, "Low Risk", NamedTextColor.YELLOW, plugin.bet("low-risk")));
		inventory.setItem(HIGH_ROLLER_SLOT, betItem(Material.DIAMOND, "High Roller", NamedTextColor.AQUA, plugin.bet("high-roller")));
		inventory.setItem(BALANCE_SLOT, item(Material.EMERALD, Component.text("Your balance", NamedTextColor.GREEN),
				List.of(line(economy.format(economy.getBalance(player)), NamedTextColor.WHITE))));
	}

	private ItemStack betItem(Material material, String name, NamedTextColor color, SlotMachinePlugin.Bet bet) {
		return item(material, Component.text(name, color), List.of(
				line("Cost: " + economy.format(bet.cost()), NamedTextColor.GRAY),
				line("Match two: " + economy.format(bet.pair()), NamedTextColor.GRAY),
				line("Match three: " + economy.format(bet.jackpot()), NamedTextColor.GOLD)));
	}

	private static Component line(String text, NamedTextColor color) {
		return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
	}

	private static ItemStack item(Material material, Component name, List<Component> lore) {
		ItemStack stack = new ItemStack(material);
		ItemMeta meta = stack.getItemMeta();
		meta.displayName(name.decoration(TextDecoration.ITALIC, false));
		meta.lore(lore);
		stack.setItemMeta(meta);
		return stack;
	}

	@EventHandler
	public void onClick(InventoryClickEvent event) {
		if (!(event.getView().getTopInventory().getHolder() instanceof Holder)) return;
		event.setCancelled(true);
		if (!(event.getWhoClicked() instanceof Player player)) return;
		if (event.getClickedInventory() != event.getView().getTopInventory()) return;
		String key = switch (event.getSlot()) {
			case LOW_RISK_SLOT -> "low-risk";
			case HIGH_ROLLER_SLOT -> "high-roller";
			default -> null;
		};
		if (key == null) return;
		spin(player, plugin.bet(key));
		fill(event.getView().getTopInventory(), player);
	}

	@EventHandler
	public void onDrag(InventoryDragEvent event) {
		if (event.getView().getTopInventory().getHolder() instanceof Holder) event.setCancelled(true);
	}

	private void spin(Player player, SlotMachinePlugin.Bet bet) {
		if (economy.getBalance(player) < bet.cost() || !economy.withdrawPlayer(player, bet.cost()).transactionSuccess()) {
			player.sendMessage(SlotMachinePlugin.PREFIX.append(Component.text("You need "))
					.append(Component.text(economy.format(bet.cost()), NamedTextColor.RED))
					.append(Component.text(" to play.")));
			player.playSound(player, Sound.ENTITY_VILLAGER_NO, 1f, 1f);
			return;
		}

		ThreadLocalRandom random = ThreadLocalRandom.current();
		int a = random.nextInt(1, 10), b = random.nextInt(1, 10), c = random.nextInt(1, 10);
		String rolled = a + " | " + b + " | " + c;
		player.playSound(player, Sound.UI_BUTTON_CLICK, 1f, 1f);

		if (a == b && b == c) {
			economy.depositPlayer(player, bet.jackpot());
			Bukkit.broadcast(SlotMachinePlugin.PREFIX.append(player.displayName())
					.append(Component.text(" hit the JACKPOT", NamedTextColor.GREEN))
					.append(Component.text(" with " + rolled + "!")));
			for (Player online : Bukkit.getOnlinePlayers()) online.playSound(online, Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
		} else if (a == b || a == c || b == c) {
			economy.depositPlayer(player, bet.pair());
			player.sendMessage(SlotMachinePlugin.PREFIX.append(Component.text("You won "))
					.append(Component.text(economy.format(bet.pair()) + "!", NamedTextColor.GREEN)));
			player.playSound(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
		} else {
			player.sendMessage(SlotMachinePlugin.PREFIX.append(Component.text("No match. Better luck next time!")));
			player.playSound(player, Sound.ENTITY_VILLAGER_NO, 1f, 1f);
		}
		player.sendMessage(Component.text("You rolled: " + rolled));
	}
}
