# Opt-in, one garden per save. There are no automatic load/tick functions.
execute unless entity @s[type=minecraft:player,gamemode=creative,distance=..0.01] run tellraw @s {"text":"Jev Lab needs a Creative player standing on the site. 请由创造模式玩家在场地上执行。","color":"yellow"}
execute unless entity @s[type=minecraft:player,gamemode=creative,distance=..0.01] run return 0
execute unless dimension minecraft:overworld run tellraw @s {"text":"Jev Lab needs the Overworld. 请在主世界执行。","color":"yellow"}
execute unless dimension minecraft:overworld run return 0
execute if data storage jev_lab:state {claimed:1b} run tellraw @s {"text":"Jev Lab already claimed in this save. 本存档已有实验场。 /jevcity inspect Brook","color":"yellow"}
execute if data storage jev_lab:state {claimed:1b} run return 0
execute store result storage jev_lab:state players int 1 run execute if entity @a[distance=..8]
execute unless data storage jev_lab:state {players:1} run tellraw @s {"text":"Jev Lab needs 8 blocks of space from other players. 请与其他玩家保持 8 格以上距离。","color":"yellow"}
execute unless data storage jev_lab:state {players:1} run return 0
data modify storage jev_lab:state site set value 0b
execute store result storage jev_lab:state site byte 1 run function jev_lab:site
execute unless data storage jev_lab:state {site:1b} run tellraw @s {"text":"Use clear 9×9 grass or dirt on dirt, 4 air layers and no nearby chief. 请选下层为泥土、上方有四格净空的无人平地。","color":"yellow"}
execute unless data storage jev_lab:state {site:1b} run return 0

# Registration rejects an existing Brook or an overlapping charter before any blocks change.
execute store result storage jev_lab:state claimed byte 1 run jevcity create Brook ~ ~ ~ 16
execute unless data storage jev_lab:state {claimed:1b} run tellraw @s {"text":"Cannot register Brook here. Try a fresh test world. 无法登记 Brook，请换新测试存档。","color":"red"}
execute unless data storage jev_lab:state {claimed:1b} run return 0

# Enclosure, south gate, striped canopy and three beds.
fill ~-4 ~ ~-4 ~4 ~1 ~-4 minecraft:spruce_fence keep
fill ~-4 ~ ~-3 ~-4 ~1 ~1 minecraft:spruce_fence keep
fill ~4 ~ ~-3 ~4 ~1 ~1 minecraft:spruce_fence keep
fill ~-4 ~ ~2 ~-4 ~ ~3 minecraft:spruce_fence keep
fill ~4 ~ ~2 ~4 ~ ~3 minecraft:spruce_fence keep
fill ~-4 ~ ~4 ~-1 ~ ~4 minecraft:spruce_fence keep
fill ~1 ~ ~4 ~4 ~ ~4 minecraft:spruce_fence keep
setblock ~ ~ ~4 minecraft:spruce_fence_gate[facing=south] keep
setblock ~-4 ~1 ~4 minecraft:lantern keep
setblock ~4 ~1 ~4 minecraft:lantern keep
fill ~-3 ~ ~-3 ~-3 ~2 ~-3 minecraft:stripped_spruce_log keep
fill ~3 ~ ~-3 ~3 ~2 ~-3 minecraft:stripped_spruce_log keep
fill ~-3 ~3 ~-4 ~3 ~3 ~-4 minecraft:spruce_slab keep
fill ~-3 ~3 ~-3 ~3 ~3 ~-3 minecraft:stripped_spruce_log[axis=x] keep
fill ~-3 ~3 ~-2 ~3 ~3 ~-1 minecraft:white_wool keep
fill ~-3 ~3 ~-2 ~-3 ~3 ~-1 minecraft:cyan_wool replace minecraft:white_wool
fill ~-1 ~3 ~-2 ~-1 ~3 ~-1 minecraft:cyan_wool replace minecraft:white_wool
fill ~1 ~3 ~-2 ~1 ~3 ~-1 minecraft:cyan_wool replace minecraft:white_wool
fill ~3 ~3 ~-2 ~3 ~3 ~-1 minecraft:cyan_wool replace minecraft:white_wool
setblock ~-2 ~ ~-2 minecraft:orange_bed[facing=north,part=foot] keep
setblock ~-2 ~ ~-3 minecraft:orange_bed[facing=north,part=head] keep
setblock ~ ~ ~-2 minecraft:cyan_bed[facing=north,part=foot] keep
setblock ~ ~ ~-3 minecraft:cyan_bed[facing=north,part=head] keep
setblock ~2 ~ ~-2 minecraft:orange_bed[facing=north,part=foot] keep
setblock ~2 ~ ~-3 minecraft:orange_bed[facing=north,part=head] keep

# A small yard. Workstations are available for vanilla villagers to claim.
setblock ~-3 ~ ~ minecraft:lectern[facing=east] keep
setblock ~3 ~ ~ minecraft:cartography_table keep
setblock ~ ~ ~-1 minecraft:barrel[facing=south] keep
setblock ~-3 ~ ~2 minecraft:cornflower keep
setblock ~3 ~ ~2 minecraft:cornflower keep
setblock ~-3 ~ ~3 minecraft:orange_tulip keep
setblock ~3 ~ ~3 minecraft:orange_tulip keep
setblock ~-2 ~2 ~-4 minecraft:lantern keep
setblock ~2 ~2 ~-4 minecraft:lantern keep
setblock ~2 ~-1 ~2 minecraft:spruce_slab[type=top,waterlogged=true]
fill ~-1 ~-1 ~2 ~1 ~-1 ~2 minecraft:farmland[moisture=7]
fill ~-1 ~ ~2 ~1 ~ ~2 minecraft:carrots[age=7] keep

# Administrative starting assets, never a model decision or a wage.
data modify storage jev_lab:state checks set value {}
execute store result storage jev_lab:state checks.item byte 1 run item replace block ~ ~ ~-1 container.0 with minecraft:emerald 24
execute store result storage jev_lab:state checks.barrel byte 1 run jevcity store Brook ~ ~ ~-1
execute store result storage jev_lab:state checks.treasury byte 1 run jevcity economy register treasury Brook ~ ~ ~-1
execute store result storage jev_lab:state checks.west byte 1 run jevcity farm Brook ~-1 ~ ~2
execute store result storage jev_lab:state checks.center byte 1 run jevcity farm Brook ~ ~ ~2
execute store result storage jev_lab:state checks.east byte 1 run jevcity farm Brook ~1 ~ ~2
execute align xyz run summon minecraft:villager ~0.5 ~ ~1.5 {Tags:["jev_lab","jev_lab_chief"],CustomName:'{"text":"Sage"}',PersistenceRequired:1b}
execute align xyz run summon minecraft:villager ~2.5 ~ ~0.5 {Tags:["jev_lab","jev_lab_east"],CustomName:'{"text":"Iris"}',PersistenceRequired:1b}
execute align xyz run summon minecraft:villager ~-1.5 ~ ~0.5 {Tags:["jev_lab","jev_lab_west"],CustomName:'{"text":"Bram"}',PersistenceRequired:1b}
execute store result storage jev_lab:state checks.join_chief byte 1 align xyz positioned ~0.5 ~ ~1.5 run jevcity recruit Brook @e[type=minecraft:villager,tag=jev_lab_chief,distance=..0.1,limit=1]
execute store result storage jev_lab:state checks.account_chief byte 1 align xyz positioned ~0.5 ~ ~1.5 run jevcity economy register personal Brook @e[type=minecraft:villager,tag=jev_lab_chief,distance=..0.1,limit=1]
execute store result storage jev_lab:state checks.join_east byte 1 align xyz positioned ~2.5 ~ ~0.5 run jevcity recruit Brook @e[type=minecraft:villager,tag=jev_lab_east,distance=..0.1,limit=1]
execute store result storage jev_lab:state checks.account_east byte 1 align xyz positioned ~2.5 ~ ~0.5 run jevcity economy register personal Brook @e[type=minecraft:villager,tag=jev_lab_east,distance=..0.1,limit=1]
execute store result storage jev_lab:state checks.join_west byte 1 align xyz positioned ~-1.5 ~ ~0.5 run jevcity recruit Brook @e[type=minecraft:villager,tag=jev_lab_west,distance=..0.1,limit=1]
execute store result storage jev_lab:state checks.account_west byte 1 align xyz positioned ~-1.5 ~ ~0.5 run jevcity economy register personal Brook @e[type=minecraft:villager,tag=jev_lab_west,distance=..0.1,limit=1]
execute store result storage jev_lab:state checks.leader byte 1 align xyz positioned ~0.5 ~ ~1.5 run jevcity leader Brook @e[type=minecraft:villager,tag=jev_lab_chief,distance=..0.1,limit=1]
execute store result storage jev_lab:state checks.chief byte 1 align xyz positioned ~0.5 ~ ~1.5 run jev chief appoint @e[type=minecraft:villager,tag=jev_lab_chief,distance=..0.1,limit=1]
execute store result storage jev_lab:state checks.point byte 1 run jevcity charter public-point Brook publish
execute unless data storage jev_lab:state checks{item:1b,barrel:1b,treasury:1b,west:1b,center:1b,east:1b} run data modify storage jev_lab:state error set value 1b
execute unless data storage jev_lab:state checks{join_chief:1b,account_chief:1b,join_east:1b,account_east:1b,join_west:1b,account_west:1b} run data modify storage jev_lab:state error set value 1b
execute unless data storage jev_lab:state checks{leader:1b,chief:1b,point:1b} run data modify storage jev_lab:state error set value 1b
execute if data storage jev_lab:state error run tellraw @s {"text":"Brook partially set up. 部分登记失败。 /data get storage jev_lab:state checks","color":"red"}
execute if data storage jev_lab:state error run return 0
tellraw @s [{"text":"Jev Lab ready • Brook  ","color":"green","bold":true},{"text":"[Who/村民]","color":"aqua","bold":false,"clickEvent":{"action":"run_command","value":"/jev nearby"}},{"text":"  [Town/村情]","color":"gold","bold":false,"clickEvent":{"action":"run_command","value":"/jev town"}}]
return 1
