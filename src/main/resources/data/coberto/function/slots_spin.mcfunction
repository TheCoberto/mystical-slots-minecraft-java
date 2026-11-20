# Spins for @s, who can afford it. $(cost), $(pair) and $(jackpot) come from slots_bet.

# Take the bet
$scoreboard players remove @s Money $(cost)

# Roll three numbers from 1 to 9
execute store result score @s slot1 run random value 1..9
execute store result score @s slot2 run random value 1..9
execute store result score @s slot3 run random value 1..9

# 3 = all three match (jackpot), 2 = a pair, 0 = nothing
scoreboard players set @s slotsResult 0
execute if score @s slot1 = @s slot2 if score @s slot2 = @s slot3 run scoreboard players set @s slotsResult 3
execute unless score @s slotsResult matches 3 if score @s slot1 = @s slot2 run scoreboard players set @s slotsResult 2
execute unless score @s slotsResult matches 3 if score @s slot1 = @s slot3 run scoreboard players set @s slotsResult 2
execute unless score @s slotsResult matches 3 if score @s slot2 = @s slot3 run scoreboard players set @s slotsResult 2

# Payouts
$execute if score @s slotsResult matches 3 run scoreboard players add @s Money $(jackpot)
$execute if score @s slotsResult matches 2 run scoreboard players add @s Money $(pair)

# Result messages
execute if score @s slotsResult matches 0 run tellraw @s ["[",{"text":"Mystical Slots","color":"gold"},"] No match. Better luck next time!"]
$execute if score @s slotsResult matches 2 run tellraw @s ["[",{"text":"Mystical Slots","color":"gold"},"] You won ",{"text":"$(pair) Money!","color":"green"}]

# Jackpot is announced to everyone
execute if score @s slotsResult matches 3 run tellraw @a ["[",{"text":"Mystical Slots","color":"gold"},"] ",{"selector":"@s"},{"text":" hit the JACKPOT","color":"green"}," with ",{"score":{"name":"@s","objective":"slot1"}}," | ",{"score":{"name":"@s","objective":"slot2"}}," | ",{"score":{"name":"@s","objective":"slot3"}},"!"]

# What they rolled
tellraw @s ["You rolled: ",{"score":{"name":"@s","objective":"slot1"}}," | ",{"score":{"name":"@s","objective":"slot2"}}," | ",{"score":{"name":"@s","objective":"slot3"}}]

# Sounds
execute at @s run playsound minecraft:ui.button.click player @s
execute if score @s slotsResult matches 2 at @s run playsound minecraft:entity.experience_orb.pickup player @s
execute if score @s slotsResult matches 3 as @a at @s run playsound minecraft:entity.player.levelup player @s
execute if score @s slotsResult matches 0 at @s run playsound minecraft:entity.villager.no player @s
