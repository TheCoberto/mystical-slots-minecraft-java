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

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The Mystical Slots menu, laid out like the Fabric mod's: a one-row chest with
 * the balance (emerald) and a button for each bet. Clicking a bet closes the
 * menu and spins, like the Bedrock add-on.
 */
final class SlotsMenu implements Listener {
	private record BetButton(String key, String name, Material icon, int slot) {
	}

	private static final List<BetButton> BETS = List.of(
			new BetButton("low-risk", "Low Risk", Material.GOLD_INGOT, 4),
			new BetButton("high-roller", "High Roller", Material.DIAMOND, 6));
	private static final int BALANCE_SLOT = 1;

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
		Inventory inventory = Bukkit.createInventory(holder, 9, Component.text("Mystical Slots", NamedTextColor.GOLD));
		holder.inventory = inventory;

		for (int i = 0; i < 9; i++) inventory.setItem(i, item(Material.GRAY_STAINED_GLASS_PANE, Component.text(" ")));
		inventory.setItem(BALANCE_SLOT, item(Material.EMERALD,
				Component.text("Balance: ", NamedTextColor.WHITE)
						.append(Component.text(economy.format(economy.getBalance(player)), NamedTextColor.GREEN)),
				Component.text("Roll three numbers from 1 to 9.", NamedTextColor.GRAY),
				Component.text("Match two to win, or all three", NamedTextColor.GRAY),
				Component.text("for the jackpot!", NamedTextColor.GRAY)));
		for (BetButton button : BETS) {
			SlotMachinePlugin.Bet bet = plugin.bet(button.key());
			inventory.setItem(button.slot(), item(button.icon(),
					Component.text(button.name() + ": " + number(bet.cost()), NamedTextColor.YELLOW),
					Component.text("Pair " + number(bet.pair()) + " | Jackpot " + number(bet.jackpot()),
							NamedTextColor.DARK_GRAY)));
		}
		player.openInventory(inventory);
	}

	private static ItemStack item(Material material, Component name, Component... lore) {
		ItemStack stack = new ItemStack(material);
		ItemMeta meta = stack.getItemMeta();
		meta.displayName(name.decoration(TextDecoration.ITALIC, false));
		if (lore.length > 0) meta.lore(List.of(lore).stream().map(l -> l.decoration(TextDecoration.ITALIC, false)).toList());
		stack.setItemMeta(meta);
		return stack;
	}

	private static String number(double n) {
		return NumberFormat.getNumberInstance(Locale.US).format(n);
	}

	@EventHandler
	public void onClick(InventoryClickEvent event) {
		if (!(event.getView().getTopInventory().getHolder() instanceof Holder)) return;
		event.setCancelled(true);
		if (!(event.getWhoClicked() instanceof Player player)) return;
		if (event.getClickedInventory() != event.getView().getTopInventory()) return;
		for (BetButton button : BETS) {
			if (event.getSlot() != button.slot()) continue;
			// Close and spin on the next tick: closing a menu inside its own click event isn't safe.
			Bukkit.getScheduler().runTask(plugin, () -> {
				if (!(player.getOpenInventory().getTopInventory().getHolder() instanceof Holder)) return; // double click
				player.closeInventory();
				spin(player, plugin.bet(button.key()));
			});
			return;
		}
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
