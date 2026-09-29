# Vanilla Storage — manual test bench.
#
# Hands you everything docs/TEST-PLAN.md needs, as eight chests you place wherever you like: two named kit
# chests holding the blocks and items, and six unnamed chests already full of varied contents so a Storage
# Link has something to adopt the moment you place one. Stocking a network by hand was a real share of every
# previous test round.
#
# Install: copy the whole `docs/dev/vstest/` folder into `<world>/datapacks/`, so it lands as
# `<world>/datapacks/vstest/pack.mcmeta` with the functions under `data/vstest/function/`. Nothing is renamed
# on the way in: the folder in the repo *is* the datapack, laid out the way the loader reads it. It used to be
# a flat pile of `*-test.mcfunction` files plus prose telling you where each one went, and the names did not
# even match the ones the load tag and the `schedule` calls ask for — so a straight copy produced a pack that
# loaded and did nothing.
#
# Then, in game:
#   /function vstest:setup
#
# Deliberately NOT in load.json: it fills your inventory, and a function that did that on every datapack
# reload would be a trap rather than a convenience.
#
# **How it works, since it is not obvious.** These are chest *items* carrying a `container` component, not
# `/setblock` calls. Placing one transfers the component to the block entity — `BaseContainerBlockEntity`
# applies `DataComponents.CONTAINER` and `CUSTOM_NAME` on placement — so the chest you put down is already
# stocked and already named. That is what makes this eight items rather than eight coordinates: nothing has to
# be built at a fixed offset, and you can put the wall wherever your base wants it.
#
# The two named chests are the kits, so they are findable in a full inventory. The six content chests are
# deliberately unnamed: they are just stuff, and naming them would imply they mean something.
#
# Clear ~12 inventory slots before running it.
#
# **Counts in a `container` component are validated against each item's own max stack size**, and one over the
# limit fails the whole `/give` rather than that one slot. This kit asked for two Wireless Terminals, which
# stack to one (they hold a link — VSItems), so the chest never arrived and the other seven did:
# `ItemStack.validateComponents` walks the contents and errors with "was larger than maximum" from
# `validateContainedItemSizes`. Worth knowing that a command failing inside a function prints nothing at all,
# so the symptom was seven chests and no error anywhere; pasting the line into chat is what produced the
# message. Anything single-stack in here stays at `count:1`.

say [vstest] Two named kit chests and six stocked ones. Place the six in a row and they are one cluster.

# --- Kit 1: every block and item this mod adds ---------------------------------------------------------
give @s minecraft:chest[custom_name={text:"Vanilla Storage Kit",color:"gold"},container=[{slot:0,item:{id:"vstorage:network_hub",count:4}},{slot:1,item:{id:"vstorage:storage_trim",count:64}},{slot:2,item:{id:"vstorage:storage_link",count:8}},{slot:3,item:{id:"vstorage:storage_terminal",count:4}},{slot:4,item:{id:"vstorage:crafting_terminal",count:2}},{slot:5,item:{id:"vstorage:tuner",count:1}},{slot:6,item:{id:"vstorage:storage_manual",count:1}},{slot:7,item:{id:"vstorage:config_card",count:4}},{slot:8,item:{id:"vstorage:import_node",count:4}},{slot:9,item:{id:"vstorage:export_node",count:4}},{slot:10,item:{id:"vstorage:stock_node",count:4}},{slot:11,item:{id:"vstorage:artisan_bench",count:2}},{slot:12,item:{id:"vstorage:salvage_bench",count:2}},{slot:13,item:{id:"vstorage:armory_rack",count:4}},{slot:14,item:{id:"vstorage:storage_monitor",count:4}},{slot:15,item:{id:"vstorage:tool_link",count:4}},{slot:16,item:{id:"vstorage:backpack_dock",count:2}},{slot:17,item:{id:"vstorage:resonator",count:2}},{slot:18,item:{id:"vstorage:beacon_uplink",count:2}},{slot:19,item:{id:"vstorage:echo_anchor",count:2}},{slot:20,item:{id:"vstorage:wireless_terminal",count:1}},{slot:21,item:{id:"vstorage:sub_recipe_upgrade",count:2}},{slot:22,item:{id:"vstorage:bulk_upgrade",count:2}},{slot:23,item:{id:"vstorage:speed_upgrade",count:3}},{slot:24,item:{id:"vstorage:workstation_upgrade",count:2}},{slot:25,item:{id:"vstorage:storage_chip",count:16}},{slot:26,item:{id:"vstorage:backpack_terminal_upgrade",count:1}}]]

# --- Kit 2: what the vanilla side of the plan needs ----------------------------------------------------
# 164 iron blocks is exactly a four-layer beacon pyramid (9 + 25 + 49 + 81), which lane 2's wireless rows
# need and which is otherwise the slowest thing in the plan to gather. The last slot is a shulker box that
# already holds bread and torches, for the Backpack Dock rows.
give @s minecraft:chest[custom_name={text:"Test Support Kit",color:"gold"},container=[{slot:0,item:{id:"minecraft:chest",count:64}},{slot:1,item:{id:"minecraft:barrel",count:32}},{slot:2,item:{id:"minecraft:crafting_table",count:4}},{slot:3,item:{id:"minecraft:furnace",count:4}},{slot:4,item:{id:"minecraft:blast_furnace",count:2}},{slot:5,item:{id:"minecraft:grindstone",count:2}},{slot:6,item:{id:"minecraft:anvil",count:2}},{slot:7,item:{id:"minecraft:enchanting_table",count:2}},{slot:8,item:{id:"minecraft:bookshelf",count:16}},{slot:9,item:{id:"minecraft:beacon",count:1}},{slot:10,item:{id:"minecraft:iron_block",count:64}},{slot:11,item:{id:"minecraft:iron_block",count:64}},{slot:12,item:{id:"minecraft:iron_block",count:36}},{slot:13,item:{id:"minecraft:hopper",count:8}},{slot:14,item:{id:"minecraft:red_dye",count:16}},{slot:15,item:{id:"minecraft:lime_dye",count:16}},{slot:16,item:{id:"minecraft:light_blue_dye",count:16}},{slot:17,item:{id:"minecraft:shulker_box",count:1}},{slot:18,item:{id:"minecraft:bundle",count:1}},{slot:19,item:{id:"minecraft:ender_pearl",count:8}},{slot:20,item:{id:"minecraft:amethyst_block",count:8}},{slot:21,item:{id:"minecraft:echo_shard",count:8}},{slot:22,item:{id:"minecraft:lever",count:4}},{slot:23,item:{id:"minecraft:stone_button",count:4}},{slot:24,item:{id:"minecraft:repeater",count:4}},{slot:25,item:{id:"minecraft:redstone",count:64}},{slot:26,item:{id:"minecraft:shulker_box",count:1,components:{"minecraft:container":[{slot:0,item:{id:"minecraft:bread",count:20}},{slot:1,item:{id:"minecraft:torch",count:32}}]}}}]]

# --- The six content chests: place them in a row and they are one cluster ------------------------------
# Unnamed on purpose. Put them side by side and a Storage Link adopts all six at once (OVERVIEW §3.1).

# Building blocks. Bulk counts, so the ">32" search and the count sort have something to sort.
give @s minecraft:chest[container=[{slot:0,item:{id:"minecraft:cobblestone",count:64}},{slot:1,item:{id:"minecraft:stone",count:64}},{slot:2,item:{id:"minecraft:dirt",count:64}},{slot:3,item:{id:"minecraft:sand",count:48}},{slot:4,item:{id:"minecraft:gravel",count:32}},{slot:5,item:{id:"minecraft:glass",count:64}},{slot:6,item:{id:"minecraft:oak_planks",count:64}},{slot:7,item:{id:"minecraft:birch_planks",count:32}},{slot:8,item:{id:"minecraft:bricks",count:16}},{slot:9,item:{id:"minecraft:andesite",count:24}},{slot:10,item:{id:"minecraft:diorite",count:24}},{slot:11,item:{id:"minecraft:granite",count:24}}]]

# Logs, so "#logs" has eight different things to match and the name sort has near-misses.
give @s minecraft:chest[container=[{slot:0,item:{id:"minecraft:oak_log",count:64}},{slot:1,item:{id:"minecraft:birch_log",count:48}},{slot:2,item:{id:"minecraft:spruce_log",count:32}},{slot:3,item:{id:"minecraft:jungle_log",count:24}},{slot:4,item:{id:"minecraft:acacia_log",count:16}},{slot:5,item:{id:"minecraft:dark_oak_log",count:12}},{slot:6,item:{id:"minecraft:cherry_log",count:8}},{slot:7,item:{id:"minecraft:mangrove_log",count:6}}]]

# Ores and ingots. This is the chest the routing rows use: it already holds iron, which is what makes the
# top-up pass visible without configuring anything (OVERVIEW §5.1).
give @s minecraft:chest[container=[{slot:0,item:{id:"minecraft:iron_ingot",count:64}},{slot:1,item:{id:"minecraft:gold_ingot",count:48}},{slot:2,item:{id:"minecraft:copper_ingot",count:64}},{slot:3,item:{id:"minecraft:raw_iron",count:32}},{slot:4,item:{id:"minecraft:raw_gold",count:24}},{slot:5,item:{id:"minecraft:raw_copper",count:40}},{slot:6,item:{id:"minecraft:diamond",count:16}},{slot:7,item:{id:"minecraft:emerald",count:12}},{slot:8,item:{id:"minecraft:lapis_lazuli",count:32}},{slot:9,item:{id:"minecraft:redstone",count:64}},{slot:10,item:{id:"minecraft:coal",count:64}},{slot:11,item:{id:"minecraft:netherite_ingot",count:4}},{slot:12,item:{id:"minecraft:iron_nugget",count:32}},{slot:13,item:{id:"minecraft:gold_nugget",count:32}}]]

# Food and materials. Bread and torches are what the Backpack Dock's stock list asks for.
give @s minecraft:chest[container=[{slot:0,item:{id:"minecraft:bread",count:40}},{slot:1,item:{id:"minecraft:apple",count:32}},{slot:2,item:{id:"minecraft:carrot",count:24}},{slot:3,item:{id:"minecraft:potato",count:24}},{slot:4,item:{id:"minecraft:wheat",count:48}},{slot:5,item:{id:"minecraft:torch",count:64}},{slot:6,item:{id:"minecraft:stick",count:64}},{slot:7,item:{id:"minecraft:string",count:32}},{slot:8,item:{id:"minecraft:leather",count:16}},{slot:9,item:{id:"minecraft:paper",count:32}},{slot:10,item:{id:"minecraft:book",count:8}},{slot:11,item:{id:"minecraft:feather",count:16}}]]

# Ten iron pickaxes at ten different wears. An iron pickaxe has 250 durability and costs 27 nuggets of iron,
# so at the default 0.75 damage 125 is the half-worn one that returns 1 ingot + 1 nugget (27 x 0.5 x 0.75 =
# 10.125 -> 10 nuggets) and damage 25 the barely-used one that returns 2 ingots + 1 stick (27 x 0.9 x 0.75 =
# 18.2 -> 18 nuggets; 2 x 0.9 x 0.75 = 1.35 -> 1 stick). None of the ten is refused any more (OVERVIEW 4.14).
give @s minecraft:chest[container=[{slot:0,item:{id:"minecraft:iron_pickaxe",components:{"minecraft:damage":25}}},{slot:1,item:{id:"minecraft:iron_pickaxe",components:{"minecraft:damage":50}}},{slot:2,item:{id:"minecraft:iron_pickaxe",components:{"minecraft:damage":75}}},{slot:3,item:{id:"minecraft:iron_pickaxe",components:{"minecraft:damage":100}}},{slot:4,item:{id:"minecraft:iron_pickaxe",components:{"minecraft:damage":125}}},{slot:5,item:{id:"minecraft:iron_pickaxe",components:{"minecraft:damage":150}}},{slot:6,item:{id:"minecraft:iron_pickaxe",components:{"minecraft:damage":175}}},{slot:7,item:{id:"minecraft:iron_pickaxe",components:{"minecraft:damage":200}}},{slot:8,item:{id:"minecraft:iron_pickaxe",components:{"minecraft:damage":225}}},{slot:9,item:{id:"minecraft:iron_pickaxe",components:{"minecraft:damage":240}}},{slot:10,item:{id:"minecraft:iron_axe",components:{"minecraft:damage":90}}},{slot:11,item:{id:"minecraft:iron_shovel",components:{"minecraft:damage":60}}}]]

# One of every case the Salvage Bench has to answer differently. The enchanted, renamed and curse-only
# pickaxes are three separate refusal paths, and the curse-only one must be ACCEPTED: a grindstone cannot
# strip a curse, so "use a grindstone first" would be impossible advice.
give @s minecraft:chest[container=[{slot:0,item:{id:"minecraft:iron_pickaxe"}},{slot:1,item:{id:"minecraft:diamond_pickaxe"}},{slot:2,item:{id:"minecraft:netherite_pickaxe"}},{slot:3,item:{id:"minecraft:netherite_pickaxe",components:{"minecraft:damage":2000}}},{slot:4,item:{id:"minecraft:iron_chestplate"}},{slot:5,item:{id:"minecraft:iron_pickaxe",components:{"minecraft:enchantments":{"minecraft:efficiency":2}}}},{slot:6,item:{id:"minecraft:iron_pickaxe",components:{"minecraft:custom_name":{text:"Old Faithful"}}}},{slot:7,item:{id:"minecraft:iron_pickaxe",components:{"minecraft:damage":180,"minecraft:enchantments":{"minecraft:vanishing_curse":1}}}},{slot:8,item:{id:"minecraft:elytra"}},{slot:9,item:{id:"minecraft:trident"}},{slot:10,item:{id:"minecraft:totem_of_undying"}},{slot:11,item:{id:"minecraft:diamond_chestplate",components:{"minecraft:damage":300}}}]]

say [vstest] Done. Place the six unnamed chests in a row, then put a Storage Link against any of them.
