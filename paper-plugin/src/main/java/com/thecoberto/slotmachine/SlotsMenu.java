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
	private static final int LEADERBOARD_SLOT = 8;

	private final SlotMachinePlugin plugin;
	private final Economy economy;

	SlotsMenu(SlotMachinePlugin plugin, Economy economy) {
		this.plugin = plugin;
		this.economy = economy;
	}

	private static final class Holder implements InventoryHolder {
		Inventory inventory;
		/** The slot machine this menu was opened from, as world,x,y,z. */
		String machine;

		@Override
		public Inventory getInventory() {
			return inventory;
		}
	}

	void open(Player player, String machine) {
		Holder holder = new Holder();
		holder.machine = machine;
		Inventory inventory = Bukkit.createInventory(holder, 9, Component.text("Mystical Slots", NamedTextColor.GOLD));
		holder.inventory = inventory;

		for (int i = 0; i < 9; i++) inventory.setItem(i, item(Material.GRAY_STAINED_GLASS_PANE, Component.text(" ")));
		inventory.setItem(BALANCE_SLOT, item(Material.EMERALD,
				Component.text("Balance: ", NamedTextColor.WHITE)
						.append(Component.text(economy.format(economy.getBalance(player)), NamedTextColor.GREEN)),
				Component.text("Roll three numbers from 1 to 9.", NamedTextColor.GRAY),
				Component.text("Match two or three to win.", NamedTextColor.GRAY),
				Component.text("Lucky 7s show up more often:", NamedTextColor.GRAY),
				Component.text("7 7 7 is the JACKPOT!", NamedTextColor.GOLD)));
		for (BetButton button : BETS) {
			SlotMachinePlugin.Bet bet = plugin.bet(button.key());
			inventory.setItem(button.slot(), item(button.icon(),
					Component.text(button.name() + ": " + number(bet.cost()), NamedTextColor.YELLOW),
					Component.text("Pair: " + number(bet.pair()), NamedTextColor.GRAY),
					Component.text("Three of a kind: " + number(bet.triple()), NamedTextColor.GRAY),
					Component.text("7 7 7: " + number(bet.jackpot()), NamedTextColor.GOLD)));
		}
		inventory.setItem(LEADERBOARD_SLOT, item(Material.BOOK, Component.text("Leaderboard", NamedTextColor.YELLOW),
				Component.text("See who's won and lost the most.", NamedTextColor.GRAY),
				Component.text("Click, or type /slotstop", NamedTextColor.DARK_GRAY)));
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
		String machine = ((Holder) event.getView().getTopInventory().getHolder()).machine;
		if (event.getSlot() == LEADERBOARD_SLOT) {
			Bukkit.getScheduler().runTask(plugin, () -> {
				player.closeInventory();
				plugin.showLeaderboard(player);
			});
			return;
		}
		for (BetButton button : BETS) {
			if (event.getSlot() != button.slot()) continue;
			// Close and spin on the next tick: closing a menu inside its own click event isn't safe.
			Bukkit.getScheduler().runTask(plugin, () -> {
				if (!(player.getOpenInventory().getTopInventory().getHolder() instanceof Holder)) return; // double click
				player.closeInventory();
				spin(player, plugin.bet(button.key()), machine);
			});
			return;
		}
	}

	@EventHandler
	public void onDrag(InventoryDragEvent event) {
		if (event.getView().getTopInventory().getHolder() instanceof Holder) event.setCancelled(true);
	}

	private void spin(Player player, SlotMachinePlugin.Bet bet, String machine) {
		if (economy.getBalance(player) < bet.cost() || !economy.withdrawPlayer(player, bet.cost()).transactionSuccess()) {
			player.sendMessage(SlotMachinePlugin.PREFIX.append(Component.text("You need "))
					.append(Component.text(economy.format(bet.cost()), NamedTextColor.RED))
					.append(Component.text(" to play.")));
			player.playSound(player, Sound.ENTITY_VILLAGER_NO, 1f, 1f);
			return;
		}

		int a = plugin.roll(), b = plugin.roll(), c = plugin.roll();
		String rolled = a + " | " + b + " | " + c;
		player.playSound(player, Sound.UI_BUTTON_CLICK, 1f, 1f);
		double won = SlotMachinePlugin.payout(bet, a, b, c);
		plugin.houseTakes(bet.cost());
		if (won > 0) {
			plugin.housePays(won);
			economy.depositPlayer(player, won);
		}

		SlotStats.Outcome outcome;
		if (a == b && b == c && a == 7) {
			outcome = SlotStats.Outcome.JACKPOT;
			Bukkit.broadcast(SlotMachinePlugin.PREFIX.append(player.displayName())
					.append(Component.text(" hit the 7 7 7 JACKPOT", NamedTextColor.GOLD))
					.append(Component.text(" and won "))
					.append(Component.text(economy.format(won) + "!", NamedTextColor.GREEN)));
			for (Player online : Bukkit.getOnlinePlayers()) online.playSound(online, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
		} else if (a == b && b == c) {
			outcome = SlotStats.Outcome.TRIPLE;
			Bukkit.broadcast(SlotMachinePlugin.PREFIX.append(player.displayName())
					.append(Component.text(" rolled three of a kind", NamedTextColor.GREEN))
					.append(Component.text(" (" + rolled + ") and won " + economy.format(won) + "!")));
			player.playSound(player, Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
		} else if (won > 0) {
			outcome = SlotStats.Outcome.PAIR;
			player.sendMessage(SlotMachinePlugin.PREFIX.append(Component.text("You won "))
					.append(Component.text(economy.format(won) + "!", NamedTextColor.GREEN)));
			player.playSound(player, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
		} else {
			outcome = SlotStats.Outcome.LOSS;
			player.sendMessage(SlotMachinePlugin.PREFIX.append(Component.text("No match. Better luck next time!")));
			player.playSound(player, Sound.ENTITY_VILLAGER_NO, 1f, 1f);
		}
		// Two 7s is one away from the jackpot: let them know how close it was.
		int sevens = (a == 7 ? 1 : 0) + (b == 7 ? 1 : 0) + (c == 7 ? 1 : 0);
		if (sevens == 2) {
			player.sendMessage(Component.text("So close! One more 7 was the jackpot!", NamedTextColor.GOLD));
			player.playSound(player, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 0.7f);
		}
		player.sendMessage(Component.text("You rolled: " + rolled));
		plugin.stats().record(machine, player.getUniqueId(), player.getName(), bet.cost(), won, outcome);
		Bukkit.getPluginManager().callEvent(new SlotSpinEvent(player, machine, bet.cost(), won, outcome.name(), rolled));
	}
}
