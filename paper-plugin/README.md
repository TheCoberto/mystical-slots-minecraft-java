# Mystical Slots (Paper plugin)

Server-side version of the Mystical Slots for Paper servers. Players don't need any mods, and it works for Bedrock players joining through Geyser.

Bets come out of the server economy through [Vault](https://www.spigotmc.org/resources/vault.34315/), so an economy plugin like EssentialsX is needed.

## Use
- `/slots give [player]` gives a **Slot Machine** block. Place it anywhere. Breaking it drops the Slot Machine again. It's red glazed terracotta by default (vanilla blocks only, since players have no mods); change `block` in the config.
- Admins can also look at any existing block and run `/slots create` to make it a slot machine. `/slots remove` turns one back into a plain block, and `/slots list` shows them all.
- Right-click a slot machine to open the menu, laid out like the Fabric mod's. Click the gold ingot (Low Risk) or the diamond (High Roller); the menu closes and the reels spin. The emerald shows your balance. Sneak to place blocks against a machine.
- Only admins and players in creative can break slot machines, and they can't be blown up or moved by pistons.

| Bet | Cost | Match two | Match three (jackpot) |
| --- | --- | --- | --- |
| Low Risk | 100 | 200 | 2,905 |
| High Roller | 10,000 | 20,000 | 290,569 |

The amounts are in `plugins/SlotMachine/config.yml`.

Permissions: `slotmachine.admin` (op by default) for `/slots` and breaking slot machines (creative players can too), `slotmachine.use` (everyone by default) to play.

## Build
```
./gradlew build
```
Needs JDK 21 or newer (JDK 25 is fine). The jar ends up in `build/libs/`.
