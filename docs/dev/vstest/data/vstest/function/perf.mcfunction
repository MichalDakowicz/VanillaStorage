# Vanilla Storage — the diff scan under a saturated budget.
#
# The point of this one is that it does NOT need a 512-cluster network to measure the number that matters.
# Per-tick scan cost is capped by maxScansPerTick (default 8), so any network with at least that many clusters
# pays the same per tick as the largest one imaginable — the difference is only how often each cluster comes
# round (asserted in ScanBudgetTest). So this builds 16 independent clusters, saturating the budget, and reads
# the measured cost.
#
# Ships in the same datapack as smoke.mcfunction (install instructions are in its header) and is in the
# `minecraft:load` tag with it, so it also runs on every world load; `/function vstest:perf` re-runs it by
# hand. Read the [/vstorage] Index line; the second reading is the warm one.

say [vstest] --- scan budget: 16 independent clusters ---
forceload add 16 16 56 24
fill 18 -60 18 56 -56 24 air

setblock 20 -60 20 minecraft:barrel
setblock 22 -60 20 minecraft:barrel
setblock 24 -60 20 minecraft:barrel
setblock 26 -60 20 minecraft:barrel
setblock 28 -60 20 minecraft:barrel
setblock 30 -60 20 minecraft:barrel
setblock 32 -60 20 minecraft:barrel
setblock 34 -60 20 minecraft:barrel
setblock 36 -60 20 minecraft:barrel
setblock 38 -60 20 minecraft:barrel
setblock 40 -60 20 minecraft:barrel
setblock 42 -60 20 minecraft:barrel
setblock 44 -60 20 minecraft:barrel
setblock 46 -60 20 minecraft:barrel
setblock 48 -60 20 minecraft:barrel
setblock 50 -60 20 minecraft:barrel
setblock 20 -59 20 vstorage:storage_link
setblock 22 -59 20 vstorage:storage_link
setblock 24 -59 20 vstorage:storage_link
setblock 26 -59 20 vstorage:storage_link
setblock 28 -59 20 vstorage:storage_link
setblock 30 -59 20 vstorage:storage_link
setblock 32 -59 20 vstorage:storage_link
setblock 34 -59 20 vstorage:storage_link
setblock 36 -59 20 vstorage:storage_link
setblock 38 -59 20 vstorage:storage_link
setblock 40 -59 20 vstorage:storage_link
setblock 42 -59 20 vstorage:storage_link
setblock 44 -59 20 vstorage:storage_link
setblock 46 -59 20 vstorage:storage_link
setblock 48 -59 20 vstorage:storage_link
setblock 50 -59 20 vstorage:storage_link
fill 20 -59 21 51 -59 21 vstorage:storage_trim
setblock 52 -59 21 vstorage:network_hub
setblock 52 -58 21 vstorage:storage_terminal

# Something to find, so the scan has real slots to walk rather than empty containers.
item replace block 20 -60 20 container.0 with minecraft:iron_ingot 64
item replace block 22 -60 20 container.0 with minecraft:iron_ingot 64
item replace block 24 -60 20 container.0 with minecraft:iron_ingot 64
item replace block 26 -60 20 container.0 with minecraft:iron_ingot 64
item replace block 28 -60 20 container.0 with minecraft:iron_ingot 64
item replace block 30 -60 20 container.0 with minecraft:iron_ingot 64
item replace block 32 -60 20 container.0 with minecraft:iron_ingot 64
item replace block 34 -60 20 container.0 with minecraft:iron_ingot 64

say [vstest] EXPECT 1 network ACTIVE with 16 link(s)
vstorage graph
schedule function vstest:perf_report 100t append
schedule function vstest:perf_report 600t append
