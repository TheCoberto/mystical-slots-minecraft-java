# Shared by the slots_*_bet functions: $(cost), $(pair) and $(jackpot) come from them.

# Scoreboards the slots need (does nothing for ones that already exist)
scoreboard objectives add Money dummy
scoreboard objectives add slot1 dummy
scoreboard objectives add slot2 dummy
scoreboard objectives add slot3 dummy
scoreboard objectives add slotsResult dummy

# Spin if the player can pay, and stop there
$execute as @p if score @s Money matches $(cost).. run return run function coberto:slots_spin {cost:$(cost),pair:$(pair),jackpot:$(jackpot)}

# Not enough money: tell them
$execute as @p run tellraw @s ["[",{"text":"Mystical Slots","color":"gold"},"] You need ",{"text":"$(cost) Money","color":"red"}," to play."]
execute as @p at @s run playsound minecraft:entity.villager.no player @s
