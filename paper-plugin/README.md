# Mystical Slots (Paper plugin)

Server-side version of the Mystical Slots for Paper servers. Players don't need any mods, and it works for Bedrock players joining through Geyser.

Bets come out of the server economy through [Vault](https://www.spigotmc.org/resources/vault.34315/), so an economy plugin like EssentialsX is needed.

## Use
- `/slots give [player]` gives a **Slot Machine** block. Place it anywhere. Breaking it drops the Slot Machine again. It's red glazed terracotta by default (vanilla blocks only, since players have no mods); change `block` in the config.
- Admins can also look at any existing block and run `/slots create` to make it a slot machine. `/slots remove` turns one back into a plain block, and `/slots list` shows them all.
- Right-click a slot machine to open the menu, laid out like the Fabric mod's. Click the gold ingot (Low Risk) or the diamond (High Roller); the menu closes and the reels spin. The emerald shows your balance. Sneak to place blocks against a machine.
- Only admins and players in creative can break slot machines, and they can't be blown up or moved by pistons.

| Bet | Cost | Pair | Three of a kind | 7 7 7 (jackpot) |
| --- | --- | --- | --- | --- |
| Low Risk | 100 | 150 | 1,000 | 1,777 |
| High Roller | 10,000 | 15,000 | 100,000 | 177,777 |

The reels land on 7 three times as often as any other number, so 7 7 7 hits about once every 49 spins and two 7s ("so close!") come up a lot. About 37% of spins win something, but on average each bet pays back about 93%, so the house keeps about 7% over time. The amounts and reel weights are in `plugins/SlotMachine/config.yml`; the console says the payback on startup and warns if it goes over 100%. Updating from 1.5.x replaces the old bets in the config once.

Bets go into a house account (`slots-house` by default, `house-account` in the config) and winnings are paid out of it. If the house runs dry, winners still get paid in full. `/slots house` shows its balance and `/slots house pay <player> <amount>` pays someone from it, for events or prizes.

Everyone can see the leaderboard with `/slotstop` or the book in the slots menu: the biggest winners and losers, the house's balance and your own record.

`/slots stats` shows how much money has gone into the machines, how much they paid out and the house's profit, for all machines and for the one you're looking at. `/slots stats <player>` shows how much one player has put in, won back and lost overall, and `/slots stats top` lists the biggest losers and winners. `/slots stats reset` starts over. The numbers are kept in `plugins/SlotMachine/stats.yml`.

Permissions: `slotmachine.admin` (op by default) for `/slots` (including stats) and breaking slot machines (creative players can too), `slotmachine.use` (everyone by default) to play.

## Build
```
./gradlew build
```
Needs JDK 21 or newer (JDK 25 is fine). The jar ends up in `build/libs/`.
