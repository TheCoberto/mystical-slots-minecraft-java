package com.thecoberto.slotmachine;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired after every paid spin, once the bet is taken and any winnings are paid. Other plugins
 * (Coberto's Utilities) listen to it to keep track of spending. Informational: it can't be cancelled.
 */
public final class SlotSpinEvent extends Event {
	private static final HandlerList HANDLERS = new HandlerList();

	private final Player player;
	private final String machine, outcome, rolled;
	private final double bet, won;

	SlotSpinEvent(Player player, String machine, double bet, double won, String outcome, String rolled) {
		this.player = player;
		this.machine = machine;
		this.bet = bet;
		this.won = won;
		this.outcome = outcome;
		this.rolled = rolled;
	}

	public Player getPlayer() { return player; }
	/** The machine's key: "world,x,y,z". */
	public String getMachine() { return machine; }
	/** The machine block's location, or the player's when the machine's world isn't loaded. */
	public Location getLocation() {
		String[] p = machine.split(",");
		World world = p.length == 4 ? Bukkit.getWorld(p[0]) : null;
		if (world == null) return player.getLocation();
		try {
			return new Location(world, Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
		} catch (NumberFormatException e) {
			return player.getLocation();
		}
	}
	/** Money bet on the spin. */
	public double getBet() { return bet; }
	/** Money paid out (0 on a loss). */
	public double getWon() { return won; }
	/** LOSS, PAIR, TRIPLE or JACKPOT. */
	public String getOutcome() { return outcome; }
	/** What came up, like "7 | 7 | 3". */
	public String getRolled() { return rolled; }

	@Override
	public HandlerList getHandlers() { return HANDLERS; }

	public static HandlerList getHandlerList() { return HANDLERS; }
}
