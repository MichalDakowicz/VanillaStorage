# Vanilla Storage — graph and block smoke test.
#
# The graph's unit tests run without Minecraft, which is what keeps them instant, so this is how the
# game-facing half gets checked: real block placements in a real world, driven from a datapack function so a
# headless server can run it.
#
# Install: copy the whole `docs/dev/vstest/` folder into `<world>/datapacks/`, so it lands as
# `<world>/datapacks/vstest/pack.mcmeta` with the functions under `data/vstest/function/`. Nothing is renamed
# on the way in: the folder in the repo *is* the datapack, laid out the way the loader reads it. It used to be
# a flat pile of `*-test.mcfunction` files plus prose telling you where each one went, and the names did not
# even match the ones the load tag and the `schedule` calls ask for — so a straight copy produced a pack that
# loaded and did nothing.
#
# This function is in `minecraft:load` (`data/minecraft/tags/function/load.json`), so it runs on every world
# load and every `/reload`. Read the log for [vstest] and [/vstorage] lines.
#
# The format pair in pack.mcmeta is load-bearing: a bare `pack_format` is refused above format 81, and a
# `min_format` at or below 81 makes the loader demand a `supported_formats` field instead — 107/999 is the
# pair that loads cleanly on 26.2.
#
# Two things learned the hard way, both of which made a working mod look broken:
#   * forceload first. setblock fails *silently* in an unloaded chunk, and a load function runs before
#     anything has pulled these chunks in.
#   * clear the volume first. Blocks left by an earlier run persist in the world AND in the saved graph, so
#     without this the expectations drift and every number looks wrong.

say [vstest] --- reset ---
forceload add 8 8 20 20
fill 8 -60 8 20 -50 20 air
kill @e[type=item]

say [vstest] --- build ---
setblock 10 -60 10 minecraft:chest
setblock 11 -60 10 minecraft:chest
setblock 12 -60 10 minecraft:barrel
setblock 10 -59 10 vstorage:storage_link
setblock 11 -59 10 vstorage:storage_trim
setblock 12 -59 10 vstorage:storage_trim
setblock 13 -59 10 vstorage:network_hub
setblock 13 -58 10 vstorage:storage_terminal
say [vstest] EXPECT 1 network ACTIVE, 5 nodes, 1 hub, 1 link, 1 terminal
vstorage graph
say [vstest] EXPECT 3 containers, 3 online, ACTIVE
vstorage cluster 10 -59 10

say [vstest] --- cut the trim run --- EXPECT 2 networks, one INERT one ACTIVE
setblock 12 -59 10 air
vstorage graph

say [vstest] --- rejoin, add a second hub --- EXPECT 1 network HUB_CONFLICT, 2 hubs
setblock 12 -59 10 vstorage:storage_trim
setblock 9 -59 10 vstorage:network_hub
vstorage graph

say [vstest] --- remove the extra hub --- EXPECT ACTIVE again, 1 hub
setblock 9 -59 10 air
vstorage graph

say [vstest] --- swap a trim for a hub in place --- EXPECT HUB_CONFLICT, 5 nodes, 2 hubs
say [vstest] (this is the case where placement and removal both fire for one position)
setblock 11 -59 10 vstorage:network_hub
vstorage graph
say [vstest] --- swap it back --- EXPECT ACTIVE, 5 nodes, 1 hub
setblock 11 -59 10 vstorage:storage_trim
vstorage graph

say [vstest] --- break a container --- EXPECT 2 containers
setblock 12 -60 10 air
vstorage cluster 10 -59 10

say [vstest] --- grow the cluster --- EXPECT 4 containers
setblock 12 -60 10 minecraft:barrel
setblock 13 -60 10 minecraft:chest
vstorage cluster 10 -59 10

say [vstest] --- break the link --- EXPECT link count 0
setblock 10 -59 10 air
vstorage graph

# The wood-variant round trip that used to be here is gone with the variants themselves (OVERVIEW §8.2). What
# replaced it is the thing §4.16 added that most needs a real world: a cable and a trim are one network, and
# breaking the middle of a run really splits it. The Tuner's cut gesture is not scriptable — there is no command
# for it — so that half stays a manual test-plan row.
say [vstest] --- cables and trims are one network --- EXPECT network count 1 covering 3 nodes
setblock 10 -59 12 vstorage:cable
setblock 10 -59 13 vstorage:cable
setblock 10 -59 14 vstorage:storage_trim
vstorage graph

say [vstest] --- break the middle of the run --- EXPECT 2 networks
setblock 10 -59 13 air
vstorage graph

say [vstest] --- and it drops itself --- EXPECT a cable item
setblock 10 -59 12 air destroy
execute if items entity @e[type=item,limit=1] contents vstorage:cable run say [vstest] PASS the cable dropped itself
execute unless items entity @e[type=item,limit=1] contents vstorage:cable run say [vstest] FAIL no cable dropped
kill @e[type=item]
setblock 10 -59 14 air
say [vstest] done

say [vstest] --- item index: stock a cluster and let the diff scan find it ---
# The index is never told about items a player or another mod puts in a chest — the staggered diff scan is
# what notices (OVERVIEW §10). So this fills two containers behind the mod's back and then waits, which is
# exactly the case the scan exists for. The wait matters: at the default scanInterval of 20 ticks a cluster
# is read about once a second, so checking immediately would prove nothing either way.
setblock 10 -60 10 minecraft:chest
setblock 11 -60 10 minecraft:barrel
item replace block 10 -60 10 container.0 with minecraft:iron_ingot 64
item replace block 10 -60 10 container.1 with minecraft:redstone 32
item replace block 11 -60 10 container.0 with minecraft:diamond 5
setblock 10 -59 10 vstorage:storage_link
say [vstest] EXPECT in ~3s: cluster 10,-59,10 with 3 item(s), 3/108 slots
schedule function vstest:index 60t append
# Routing runs after the index has seen the stocked containers, and once — it changes what is stored, so a
# second run would be measuring a different world than the one its expectations were written against.
schedule function vstest:route 120t append
