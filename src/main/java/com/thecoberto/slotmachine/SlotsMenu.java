package com.thecoberto.slotmachine;

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.scoreboard.ReadableScoreboardScore;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * The Mystical Slots menu: a one-row chest showing the player's balance and a
 * button for each bet. Items in it can't be taken; clicking a bet closes the
 * menu and places that bet.
 */
public class SlotsMenu extends GenericContainerScreenHandler {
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

	private final ServerPlayerEntity player;

	private SlotsMenu(int syncId, PlayerInventory playerInventory, ServerPlayerEntity player) {
		super(ScreenHandlerType.GENERIC_9X1, syncId, playerInventory, buildDisplay(player), 1);
		this.player = player;
	}

	public static void open(ServerPlayerEntity player) {
		player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
				(syncId, inventory, p) -> new SlotsMenu(syncId, inventory, player),
				Text.literal("Mystical Slots").formatted(Formatting.GOLD)));
	}

	private static SimpleInventory buildDisplay(ServerPlayerEntity player) {
		SimpleInventory display = new SimpleInventory(9);
		for (int i = 0; i < 9; i++) display.setStack(i, named(Items.GRAY_STAINED_GLASS_PANE, Text.literal(" ")));

		display.setStack(BALANCE_SLOT, named(Items.EMERALD,
				Text.literal("Balance: ").formatted(Formatting.WHITE)
						.append(Text.literal(format(getMoney(player)) + " Money").formatted(Formatting.GREEN)),
				Text.literal("Roll three numbers from 1 to 9.").formatted(Formatting.GRAY),
				Text.literal("Match two to win, or all three").formatted(Formatting.GRAY),
				Text.literal("for the jackpot!").formatted(Formatting.GRAY)));

		for (int i = 0; i < BETS.size(); i++) {
			Bet bet = BETS.get(i);
			display.setStack(BET_SLOTS[i], named(bet.icon(),
					Text.literal(bet.name() + ": " + format(bet.cost())).formatted(Formatting.YELLOW),
					Text.literal("Pair " + format(bet.pair()) + " | Jackpot " + format(bet.jackpot()))
							.formatted(Formatting.DARK_GRAY)));
		}
		return display;
	}

	private static ItemStack named(Item item, Text name, Text... lore) {
		ItemStack stack = new ItemStack(item);
		stack.set(DataComponentTypes.ITEM_NAME, name);
		if (lore.length > 0) {
			// Lore is italic purple by default; keep the colors set above.
			stack.set(DataComponentTypes.LORE, new LoreComponent(
					List.of(lore).stream().map(t -> (Text) t.copy().styled(s -> s.withItalic(false))).toList()));
		}
		return stack;
	}

	@Override
	public void onSlotClick(int slotIndex, int button, SlotActionType actionType, PlayerEntity clicker) {
		// Nothing in the menu (or the player's inventory, while it's open) moves.
		for (int i = 0; i < BETS.size(); i++) {
			if (slotIndex == BET_SLOTS[i] && actionType == SlotActionType.PICKUP) {
				SlotMachine.placeBet(player, BETS.get(i));
				break;
			}
		}
		syncState();
	}

	@Override
	public ItemStack quickMove(PlayerEntity clicker, int slot) {
		return ItemStack.EMPTY;
	}

	@Override
	public boolean canUse(PlayerEntity clicker) {
		return true;
	}

	static int getMoney(ServerPlayerEntity player) {
		Scoreboard scoreboard = player.getScoreboard();
		ScoreboardObjective money = scoreboard.getNullableObjective("Money");
		if (money == null) return 0;
		ReadableScoreboardScore score = scoreboard.getScore(player, money);
		return score == null ? 0 : score.getScore();
	}

	private static String format(int n) {
		return NumberFormat.getIntegerInstance(Locale.US).format(n);
	}
}
