package com.thecoberto.slotmachine;

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.Scoreboard;

/**
 * The Mystical Slots menu: a one-row chest showing the player's balance and a
 * button for each bet. Items in it can't be taken; clicking a bet closes the
 * menu and places that bet.
 */
public class SlotsMenu extends ChestMenu {
	public record Bet(String name, int cost, int pair, int jackpot, String function, Item icon) {}

	/**
	 * Shown in the menu only. The real costs and payouts are in the functions
	 * (data/coberto/function/slots_*_bet.mcfunction), so change both together.
	 */
	private static final List<Bet> BETS = List.of(
			new Bet("Low Risk", 100, 200, 2905, "slots_low_risk_bet", Items.GOLD_INGOT),
			new Bet("High Roller", 10000, 20000, 290569, "slots_high_roller_bet", Items.DIAMOND));
	private static final int[] BET_SLOTS = {4, 6};
	private static final int BALANCE_SLOT = 1;

	private final ServerPlayer player;

	private SlotsMenu(int containerId, Inventory playerInventory, ServerPlayer player) {
		super(MenuType.GENERIC_9x1, containerId, playerInventory, buildDisplay(player), 1);
		this.player = player;
	}

	public static void open(ServerPlayer player) {
		player.openMenu(new SimpleMenuProvider(
				(containerId, inventory, p) -> new SlotsMenu(containerId, inventory, player),
				Component.literal("Mystical Slots").withStyle(ChatFormatting.GOLD)));
	}

	private static SimpleContainer buildDisplay(ServerPlayer player) {
		SimpleContainer display = new SimpleContainer(9);
		for (int i = 0; i < 9; i++) display.setItem(i, named(Items.STAINED_GLASS_PANE.gray(), Component.literal(" ")));

		display.setItem(BALANCE_SLOT, named(Items.EMERALD,
				Component.literal("Balance: ").withStyle(ChatFormatting.WHITE)
						.append(Component.literal(format(getMoney(player)) + " Money").withStyle(ChatFormatting.GREEN)),
				Component.literal("Roll three numbers from 1 to 9.").withStyle(ChatFormatting.GRAY),
				Component.literal("Match two to win, or all three").withStyle(ChatFormatting.GRAY),
				Component.literal("for the jackpot!").withStyle(ChatFormatting.GRAY)));

		for (int i = 0; i < BETS.size(); i++) {
			Bet bet = BETS.get(i);
			display.setItem(BET_SLOTS[i], named(bet.icon(),
					Component.literal(bet.name() + ": " + format(bet.cost())).withStyle(ChatFormatting.YELLOW),
					Component.literal("Pair " + format(bet.pair()) + " | Jackpot " + format(bet.jackpot()))
							.withStyle(ChatFormatting.DARK_GRAY)));
		}
		return display;
	}

	private static ItemStack named(Item item, Component name, Component... lore) {
		ItemStack stack = new ItemStack(item);
		stack.set(DataComponents.ITEM_NAME, name);
		if (lore.length > 0) {
			// Lore is italic purple by default; keep the colors set above.
			stack.set(DataComponents.LORE, new ItemLore(
					List.of(lore).stream().map(t -> (Component) t.copy().withStyle(s -> s.withItalic(false))).toList()));
		}
		return stack;
	}

	@Override
	public void clicked(int slotIndex, int button, ContainerInput input, Player clicker) {
		// Nothing in the menu (or the player's inventory, while it's open) moves.
		for (int i = 0; i < BETS.size(); i++) {
			if (slotIndex == BET_SLOTS[i] && input == ContainerInput.PICKUP) {
				SlotMachine.placeBet(player, BETS.get(i));
				break;
			}
		}
		sendAllDataToRemote();
	}

	@Override
	public ItemStack quickMoveStack(Player clicker, int slot) {
		return ItemStack.EMPTY;
	}

	@Override
	public boolean stillValid(Player clicker) {
		return true;
	}

	static int getMoney(ServerPlayer player) {
		Scoreboard scoreboard = player.level().getScoreboard();
		Objective money = scoreboard.getObjective("Money");
		if (money == null) return 0;
		ReadOnlyScoreInfo score = scoreboard.getPlayerScoreInfo(player, money);
		return score == null ? 0 : score.value();
	}

	private static String format(int n) {
		return NumberFormat.getIntegerInstance(Locale.US).format(n);
	}
}
