# Mystical Slots
**Minecraft Java Slot Machine Mod (Fabric)**

Java Edition port of [Mystical Slots](https://github.com/TheCoberto/mystical-slots) for Bedrock. Keep the two nearly identical: change the Bedrock add-on and this mod together.

Adds a **Slot Machine** block (in the creative inventory under Functional Blocks). Use it to open the Mystical Slots menu and bet from your `Money` scoreboard score:

| Bet | Cost | Match two | Match three (jackpot) |
| --- | --- | --- | --- |
| Low Risk | 100 | 200 | 2,905 |
| High Roller | 10,000 | 20,000 | 290,569 |

Only operators and players in creative mode can break the Slot Machine.

Each spin rolls three numbers from 1 to 9. A jackpot is announced to everyone. The scoreboards it needs (`Money`, `slot1`, `slot2`, `slot3`, `slotsResult`) are created automatically. Give players money with `/scoreboard players add <player> Money <amount>`.

The bets are plain functions, so they also work without the block, e.g. from a command block button: `/function coberto:slots_low_risk_bet` or `/function coberto:slots_high_roller_bet`. They run for the nearest player.

Requires Minecraft Java **1.21.1**, [Fabric Loader](https://fabricmc.net/use/) and [Fabric API](https://modrinth.com/mod/fabric-api). Because it adds a block, it has to be installed on the server **and** by every player who joins.

## Differences from the Bedrock version
- The menu is a small chest-style screen: click the gold ingot (Low Risk) or the diamond (High Roller). The emerald shows your balance.
- The functions are `coberto:slots_low_risk_bet` and `coberto:slots_high_roller_bet` (Java functions need a namespace). They share one spin function, so the costs and payouts are each in one place.
- Spending your last coins on a spin no longer also says "You need 100 Money to play."
- The block id is the same: `coberto:slot_machine`.

## Build
```
./gradlew build
```
Building needs JDK 25 or newer to run Gradle (the mod itself targets Java 21, which Gradle downloads automatically). The jar ends up in `build/libs/`. Put it in your `.minecraft/mods` folder along with Fabric API. `./gradlew runClient` starts a test game with the mod loaded.

There is also a server-side **Paper plugin** version in [`paper-plugin/`](paper-plugin/README.md) that needs no client mods.
