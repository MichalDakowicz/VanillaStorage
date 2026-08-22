# Vanilla Storage — routing, driven from commands.
#
# Routing is the one part of the mod whose only user-facing surface is a screen, and a screen cannot be driven
# from a datapack function. `/vstorage insert` and `/vstorage extract` run exactly the code a terminal click
# runs, so this is real coverage of §5 in a real world rather than a mock of it.
#
# Runs once, scheduled after the diff scan has had time to index the containers smoke.mcfunction stocked:
# the cluster holds a full stack of 64 iron ingots, 32 redstone, and 5 diamonds.
# Ships in the same datapack as smoke.mcfunction, which is where the install instructions are.

say [vstest] --- routing ---

# A *full* stack has no merge space, so the top-up pass finds nothing and this is a new home. That is the
# right answer and the easy one to get wrong: "the cluster already contains iron" is not the test, "the
# cluster has an iron stack with room in it" is.
say [vstest] EXPECT insert 64 iron: 64 placed, one NEW_HOME step
vstorage insert 10 -59 10 minecraft:iron_ingot 64

say [vstest] EXPECT insert 12 gold: 12 placed, one NEW_HOME step (nothing holds gold yet)
vstorage insert 10 -59 10 minecraft:gold_ingot 12

say [vstest] EXPECT extract 100 iron: 100 of the 128 now held
vstorage extract 10 -59 10 minecraft:iron_ingot 100

say [vstest] EXPECT extract 999 diamond: 5, because that is all there is
vstorage extract 10 -59 10 minecraft:diamond 999

say [vstest] EXPECT extract 8 emerald: 0 in 0 steps — nothing to take, and nothing invented
vstorage extract 10 -59 10 minecraft:emerald 8

say [vstest] EXPECT the index agrees: 3 item(s) left (iron, redstone, gold) in 3 slots
vstorage index
