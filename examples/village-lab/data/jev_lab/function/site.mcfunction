# Pure site test. Compare overlapping boxes so one known block proves the whole layer.
# All four corners must be entity-ticking. No chunk tickets are added.
execute unless loaded ~-4 ~ ~-4 run return 0
execute unless loaded ~4 ~ ~-4 run return 0
execute unless loaded ~-4 ~ ~4 run return 0
execute unless loaded ~4 ~ ~4 run return 0
execute unless block ~ ~-1 ~ minecraft:grass_block unless block ~ ~-1 ~ minecraft:dirt run return 0
execute unless blocks ~-4 ~-1 ~-4 ~3 ~-1 ~4 ~-3 ~-1 ~-4 all run return 0
execute unless blocks ~-4 ~-1 ~-4 ~4 ~-1 ~3 ~-4 ~-1 ~-3 all run return 0
execute unless blocks ~-4 ~ ~-4 ~3 ~3 ~4 ~-3 ~ ~-4 all run return 0
execute unless blocks ~-4 ~ ~-4 ~4 ~3 ~3 ~-4 ~ ~-3 all run return 0
execute unless blocks ~-4 ~ ~-4 ~4 ~2 ~4 ~-4 ~1 ~-4 all run return 0
execute align xyz positioned ~-4 ~ ~-4 if entity @e[type=!minecraft:player,dx=8,dy=3,dz=8] run return 0
execute if entity @e[type=minecraft:villager,tag=jev_village_chief,distance=..36] run return 0
# Positive height and support checks also reject build limits and floating lawns.
execute if block ~ ~ ~ minecraft:air if block ~ ~3 ~ minecraft:air if block ~2 ~-2 ~2 minecraft:dirt run return 1
return 0
