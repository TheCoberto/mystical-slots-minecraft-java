# Changelog

## Paper plugin 1.7.0
- New `SlotSpinEvent`, fired after every paid spin (player, machine, bet, winnings, outcome, roll). Coberto's Utilities 1.23.0 uses it to track spending and post big wins.

## Paper plugin 1.6.2
- Fixed: placed slot machines flickered (z-fighting) from far away on Java and up close on Bedrock. Their model is now 3% bigger than the block (was 0.2%). Machines placed before this were resized on the server by command.

## Paper plugin 1.6.1

- Bets go into a house account and winnings come out of it. `/slots house` shows it, and `/slots house pay <player> <amount>` pays from it.
- Leaderboard for everyone: `/slotstop` or the book in the slots menu.

## Paper plugin 1.6.0

- Lucky 7s: the reels land on 7 more often, and 7 7 7 is now the jackpot (about 1 in 49 spins). Other three of a kinds pay less, and pairs pay 1.5x.
- Each bet pays back about 93% on average, so the house wins over time. Shown in the console and `/slots stats`.
- `/slots stats` tracks the money put into the slot machines, what they paid out and the profit, in total, per machine and per player (`/slots stats <player>`, `/slots stats top`).
- Two 7s tells you how close you were.

## Paper plugin 1.5.1

- Slot machines face whoever places them. `/slots face` turns one in place.

## Paper plugin 1.5.0

- The Slot Machine's name floats above it while you look at it.

## Paper plugin 1.4.1

- Placed slot machines show the resource pack model.

## Paper plugin 1.3.0

- The Slot Machine item has custom model data for the optional server resource pack.

## 0.3.1

- Works with Fabric Loader 0.19 too (it needed 0.20.1)

## 0.3.0

- Now for Minecraft 26.2 (Fabric). No longer works on 1.21.1

## 0.2.1
- Only operators and players in creative mode can break a Slot Machine (Fabric mod and Paper plugin 1.2.0).

## 0.2.0
- Renamed to Mystical Slots, like the Bedrock add-on.
- Paper plugin 1.1.0:
  - New Slot Machine block: get one with `/slots give`, place it anywhere, and break it to pick it up again.
  - The menu now looks like the Fabric and Bedrock ones, and closes when you pick a bet.
  - Slot machines can't be moved by pistons.

## 0.1.0
- First Java (Fabric 1.21.1) version of the Bedrock Mystical Slots add-on, plus a Paper plugin version.
