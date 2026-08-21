# Phase 2 — Manual Test Plan

Same shape as `PHASE1-TEST-PLAN.md`: do the thing, expect exactly that, write what actually happened in
**Result**. Everything here compiles and the unit tests pass, but **none of it has been in a running game
yet** — this is the round that finds out.

**Setup**

1. Creative, and a world you do not mind building in. Keep the Phase 1 network if you still have it.
2. New blocks and items in the creative tab: **Armory Rack**, **Storage Monitor**, **Storage Manual**.
3. Have on hand: dyes, a few dozen tools/armour (damaged and enchanted ones especially), a stack of chests,
   ordinary building blocks for facades.

**What changed since round 2** — the hub screen is now **320 px wide with seven tabs**: Map, Flow, Priority,
Reserves, Groups, Filter, Health.

---

## M. Hub — Flow tab (2.1)

| #   | Test                                                   | Expected result                                                                                                                                                                                 | Result                                                                                                                                                     |
| --- | ------------------------------------------------------ | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------- |
| M1  | Open Flow with nothing clicked                         | "Click an item in your inventory to see where it would go"                                                                                                                                      | success                                                                                                                                                    |
| M2  | Click an item in your inventory                        | Header restates the question ("Where would 64 × Iron Ingot go?") and lists every cluster                                                                                                        | success                                                                                                                                                    |
| M3  | Read the winning rows                                  | Chosen clusters are at the top, pulse gently, show an amount, and say **why**: "Top-up pass — already holds it" or "New home — free slot"                                                       | they show the ammount untill full stack not where all would go, also still doesnt prioritize chest with said items, it says new home on a chest with it in |
| M4  | Read the losing rows                                   | Each says the first rule that stopped it: "Filter rejects it", "Mode forbids it", "Sticky — holds none already", "No room left", "Offline — chunk not loaded", or "Eligible — lost on priority" | success                                                                                                                                                    |
| M5  | Click anywhere in the list                             | The same question runs backwards: "Where would … come from?", winners marked "Taken from here"                                                                                                  | success                                                                                                                                                    |
| M6  | Compare Flow's answer with a real deposit of that item | They agree exactly — the winners come from the real router run in simulation                                                                                                                    | success, but no real ui way to check there are no info of container contents so name stays the same                                                        |
| M7  | Ask about an item no cluster accepts                   | "Nowhere on this network would take it"                                                                                                                                                         | success                                                                                                                                                    |
| M8  | Ask on a network with two hubs                         | Screen says the network is conflicted rather than answering                                                                                                                                     | success                                                                                                                                                    |

## N. Hub — Groups tab (2.2)

| #   | Test                                                                      | Expected result                                                                                  | Result                                                                                |
| --- | ------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------- |
| N1  | Groups tab with none made                                                 | "No groups yet — New group, then Assign the clusters you picked in Priority"                     | success                                                                               |
| N2  | Press **New group**                                                       | A row appears, named "Group 1", selected                                                         | success                                                                               |
| N3  | Click the − / + on a group row                                            | Both its priorities move by 5 (shift-click: by 1)                                                | success                                                                               |
| N4  | Right-click a group row                                                   | Its mode cycles: Both → Insert → Extract → Read-only                                             | success, but the number stays uniform for all, button click updates on the plus/minus |
| N5  | Shift-click two clusters in **Priority**, then Groups → **Assign picked** | Both rows now follow the group; their priorities become the group's                              | success                                                                               |
| N6  | Now edit the group's priority                                             | **Every member moves at once** — that is the whole point of groups                               | success                                                                               |
| N7  | Click a cluster in the Map/Priority tab, then Groups → **Assign type**    | Every cluster of that same container type joins the group                                        | success                                                                               |
| N8  | Press **Delete** on a group                                               | The group goes and its members are **released** — they keep working, just no longer following it | success, but priority sometimes resets to 5,5 dont realyl know why                    |
| N9  | Reload the world                                                          | Groups and memberships persist                                                                   | success                                                                               |

## O. Hub — Health tab (2.3)

| #   | Test                                                       | Expected result                                                                                                                        | Result  |
| --- | ---------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------- | ------- |
| O1  | Open Health on a working network                           | Scan cost per tick, last scanning tick, rebuilds/min, clusters in rotation, cluster/slot/item/node counts, offline clusters, hub count | success |
| O2  | Scan cost reading                                          | Green while at or under 0.5 ms/tick, amber above it                                                                                    | success |
| O3  | Break and replace a few trims, watch "Structural rebuilds" | Rises, then falls back to 0 within a minute (sliding window, not a running total)                                                      | success |
| O4  | Unload a cluster's chunk                                   | "Offline clusters" goes amber and non-zero                                                                                             | success |
| O5  | Place a second hub                                         | "Hubs (must be 1)" reads 2 in amber                                                                                                    | success |
| O6  | Cut a trim run so two networks exist                       | Bottom line: "2 separate networks in this dimension"                                                                                   | success |

## P. Hub — Filter tab (2.14)

| #   | Test                                                     | Expected result                                                              | Result                                                                                                                      |
| --- | -------------------------------------------------------- | ---------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------- |
| P1  | Filter tab with no cluster picked                        | "Pick a cluster in the Priority tab first"                                   | success                                                                                                                     |
| P2  | Pick a cluster in Priority, return to Filter             | Shows that cluster's name, its mode line and the entry box                   | success, but clusters cant be named yet                                                                                     |
| P3  | Click an item in your inventory                          | It is listed. Clicking the same item again removes it                        | was working but after some testing it stopped, now nothing is clickable on filter page and cant even change the filter type |
| P4  | Type `#logs` and press Enter                             | A `#logs` row appears                                                        | cant type there                                                                                                             |
| P5  | Type `@minecraft` and press Enter                        | An `@minecraft` row appears                                                  | cant type there                                                                                                             |
| P6  | Click a listed row                                       | That entry is removed                                                        | was working but after some testing it stopped, now nothing is clickable on filter page and cant even change the filter type |
| P7  | Click the mode line                                      | Whitelist ⇄ Blacklist, colour changes with it                                | was working but after some testing it stopped, now nothing is clickable on filter page and cant even change the filter type |
| P8  | Click the right-hand header text                         | "Components matter" ⇄ "Components ignored"                                   | was working but after some testing it stopped, now nothing is clickable on filter page and cant even change the filter type |
| P9  | Set a whitelist of one item, then deposit something else | The cluster refuses it; routing puts it elsewhere (check in Flow)            | success                                                                                                                     |
| P10 | Remove every entry from a whitelist                      | "An empty filter accepts everything" — the cluster is usable again, not dead | success                                                                                                                     |

## Q. Terminal — resizing (2.4)

| #   | Test                                                       | Expected result                                                               | Result                                                                                                              |
| --- | ---------------------------------------------------------- | ----------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------- |
| Q1  | Look at the bottom-right of the grid                       | A small stair-step grip under the scrollbar                                   | success                                                                                                             |
| Q2  | Drag it                                                    | An outline shows the size it will become; the grid itself does not resize yet | success, but shows the entire inventory size not the terminal size, uis should be separated, different entity above |
| Q3  | Release                                                    | The terminal reopens at the new size, already populated                       | success                                                                                                             |
| Q4  | Type a search, then resize                                 | Your search text and sort survive the resize                                  | success                                                                                                             |
| Q5  | Drag far out and far in                                    | Clamped to 3–12 rows and 9–16 columns                                         | success                                                                                                             |
| Q6  | Close, walk away, reopen — and open a _different_ terminal | Same size. It follows you, not the block                                      | success                                                                                                             |
| Q7  | Relog                                                      | Size persists                                                                 | success                                                                                                             |

## R. Terminal — search, grouping, quick deposit (2.5, 2.6, 2.8)

| #   | Test                                                         | Expected result                                                             | Result                                                                                                        |
| --- | ------------------------------------------------------------ | --------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------- |
| R1  | Search `$fire` (or any word from a tooltip, not the name)    | Matches items whose tooltip contains it                                     | success                                                                                                       |
| R2  | Search `*mending` on a network with enchanted gear           | Only items with that enchantment (books included)                           | success                                                                                                       |
| R3  | Search `>64`                                                 | Only items the network holds more than 64 of. `<10` likewise                | success                                                                                                       |
| R4  | Search `>50%` with damaged tools stored                      | Only items above half durability. `<50%` for the worn ones                  | success                                                                                                       |
| R5  | Search `damaged`                                             | Damaged items only. `!damaged` for the rest                                 | success                                                                                                       |
| R6  | Search `>` or `>abc` alone                                   | Treated as ordinary text — the grid does not go blank                       | success                                                                                                       |
| R7  | Store 5+ of the same tool with different damage/enchantments | **One** row, count = all of them, small corner marker                       | success                                                                                                       |
| R8  | Click that grouped row                                       | It expands in place into the individual items; the marker turns yellow      | success                                                                                                       |
| R9  | Click one of the expanded items                              | Withdraws that exact item — that pickaxe, not "a pickaxe"                   | success, but actually item tooltips are needed to improve that, not just the nam and count, and for ALL items |
| R10 | Sort button → Durability                                     | Most-worn first; non-damageable items sort after everything                 | success                                                                                                       |
| R11 | Press **Space** with the search box unfocused                | Your inventory deposits into the network, minus the keep list, with a sound | success                                                                                                       |
| R12 | Look at the three letters by your inventory (H / O / A)      | Bright = kept. Click to toggle each                                         | success                                                                                                       |
| R13 | With H on, quick deposit                                     | Hotbar untouched. Same for offhand (O) and worn armour (A)                  | success                                                                                                       |
| R14 | Shift-right-click an item in your inventory                  | An amber corner mark appears: pinned. Quick deposit never takes it          | success, amber corner doesnt appear but doesnt deposit                                                        |
| R15 | Shift-right-click it again                                   | Unpinned                                                                    | success                                                                                                       |
| R16 | Relog and check pins and toggles                             | Both persist                                                                | success                                                                                                       |

## S. Armory Rack (2.7)

| #   | Test                                                          | Expected result                                                                | Result                                                                                           |
| --- | ------------------------------------------------------------- | ------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------ |
| S1  | Place a rack, right-click it                                  | A 54-slot double-chest screen                                                  | success                                                                                          |
| S2  | Put a sword, a pickaxe, armour in                             | Accepted                                                                       | success                                                                                          |
| S3  | Try to put in cobblestone, or any stacking item               | Refused                                                                        | failed                                                                                           |
| S4  | Try to put in a shulker box or a bundle                       | Refused — storage is not gear                                                  | failed, also config for that would be nice                                                       |
| S5  | Put a rack against a chest wall with a link                   | It joins the cluster; the terminal lists its contents                          | success                                                                                          |
| S6  | Deposit a tool into a network that has both a rack and chests | It goes to the **rack** (+25/+25 by default)                                   | success only if the rack is on a link itself, it should have block priority not cluster priority |
| S7  | Fill the rack, deposit another tool                           | Spills to the chests — refused, never voided                                   | success                                                                                          |
| S8  | Break the rack with items inside                              | Contents drop on the floor; the rack drops as itself, keeping its wood variant | success                                                                                          |
| S9  | Sneak-scroll a placed rack                                    | Frame material cycles like every other block                                   | fail                                                                                             |

## T. Storage Monitor (2.9)

| #   | Test                                                           | Expected result                                                | Result                                                                                                             |
| --- | -------------------------------------------------------------- | -------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------ |
| T1  | Place a monitor on a wall connected to the network             | Thin block, flat against the wall, facing you                  | success                                                                                                            |
| T2  | Sneak-right-click it with iron ingots                          | It now shows an iron ingot and the network's count             | fail, normmal right clicking eats the item and doesnt change anything sneak-right-clicking just doesnt do anything |
| T3  | Add or remove iron elsewhere in the network                    | The number updates within about a second, with no interaction  | cant check block doesnt work                                                                                       |
| T4  | Left-click the monitor                                         | A stack of iron arrives in your inventory; the number drops    |                                                                                                                    |
| T5  | Right-click it holding something else                          | That stack deposits into the network                           |                                                                                                                    |
| T6  | Right-click with an empty hand                                 | Actionbar names the item and the count                         |                                                                                                                    |
| T7  | Right-click an unassigned monitor with an empty hand           | "Nothing assigned — sneak-right-click with an item to set one" |                                                                                                                    |
| T8  | Left-click when the network holds none of it                   | Nothing happens, nothing is invented                           |                                                                                                                    |
| T9  | Reload the world                                               | Assignment and count survive                                   |                                                                                                                    |
| T10 | Watch F3 tick time with a wall of monitors and an idle network | No measurable cost — monitors do not tick                      |                                                                                                                    |

## U. Dyes and colour segregation (2.12)

| #   | Test                                                                                                            | Expected result                                                     | Result                                                                                                                         |
| --- | --------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------ |
| U1  | Right-click a trim with any dye                                                                                 | It takes that colour; the dye is consumed                           | success                                                                                                                        |
| U2  | Dye several trims different colours                                                                             | Each keeps its own colour                                           | success                                                                                                                        |
| U3  | Break and replace a dyed trim                                                                                   | It comes back undyed (the colour was on the block, not the item)    | cant break the blocks again, and also cant break any blocks on the world, dont drop and are painfully slow you broke something |
| U4  | With `colorSegregation = false` (default), mix colours in one run                                               | Everything still connects — colour is decoration only               | success                                                                                                                        |
| U5  | Set `network.colorSegregation = true`, reload, build a run of red trims and a run of blue meeting in the middle | They do **not** connect: two networks. `/vstorage graph` shows both | success                                                                                                                        |
| U6  | Put one **undyed** trim between them                                                                            | They connect again — undyed connects to everything                  | success                                                                                                                        |
| U7  | Dye a trim in the middle of a working run a different colour                                                    | The network splits there, immediately                               | fail, updates only after world reload                                                                                          |
| U8  | Reload the world with segregation on                                                                            | Colours and the split survive                                       | success                                                                                                                        |

## V. Camouflage / facades (2.10, 2.11)

| #   | Test                                                                               | Expected result                                                                                | Result                                                                                                                                                                       |
| --- | ---------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| V1  | Right-click a trim while holding oak planks                                        | The trim now looks like oak planks. The plank is consumed                                      | success, but after block update eg placing something next to it, and the functional blocks like hubs, terminals should still have the visual, only texture behind it changes |
| V2  | Walk away and back / reload the world                                              | The disguise is still there                                                                    | success                                                                                                                                                                      |
| V3  | Facade a run of trims through a wall                                               | The run reads as the wall                                                                      | success                                                                                                                                                                      |
| V4  | Break a facaded trim                                                               | You get the trim **and** the donor block back                                                  | succcess                                                                                                                                                                     |
| V5  | Facade an already-facaded trim with something else                                 | New disguise; the old donor pops out                                                           | new one drops but block changes                                                                                                                                              |
| V6  | Sneak + right-click a facaded trim with an empty hand                              | Disguise stripped, donor returned                                                              | success                                                                                                                                                                      |
| V7  | Try to facade with one of _our_ blocks (a trim)                                    | Refused — nothing happens                                                                      | success                                                                                                                                                                      |
| V8  | Hold the **Tuner** near facaded trims                                              | They mark themselves in yellow particles; plain wiring is copper; adopted containers are green | fail, neither facaded show nor the containers                                                                                                                                |
| V9  | Put the Tuner away                                                                 | Particles stop. The wall looks like a wall again                                               |                                                                                                                                                                              |
| V10 | Use a facade with a connected-texture or biome-tinted donor (glass, leaves, grass) | Draws like the real block, tint and all                                                        | tries, but loads in the vanilla texture (whiteish one) without applying the foliage filter                                                                                   |
| V11 | Watch FPS with a large facaded wall                                                | No worse than the same wall built for real                                                     | my pc works too well to test                                                                                                                                                 |

## W. Storage Manual (2.13)

| #   | Test                       | Expected result                                   | Result  |
| --- | -------------------------- | ------------------------------------------------- | ------- |
| W1  | Craft: book + Storage Chip | Gives a Storage Manual                            | succes  |
| W2  | Right-click it             | A page opens with a chapter title and body text   | success |
| W3  | Click < and >              | Eleven chapters cycle, page counter at the bottom | success |
| W4  | Read a chapter             | Real instructions, not placeholder text           | success |
| W5  | Press Esc                  | Closes. The game was not paused behind it         | success |

## X. Regression — Phase 1 still works

| #   | Test                                                                                              | Expected result                                                                    | Result  |
| --- | ------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------- | ------- |
| X1  | Build a fresh network: chests, link, trim, hub, terminal                                          | Works exactly as in round 2                                                        | success |
| X2  | The two [watch] items from round 1 — insert target stability (F3) and CONSOLIDATE extraction (F7) | Target does not switch on reopen; extraction takes partial stacks before full ones | success |
| X3  | `/vstorage index` on a busy network                                                               | Still well under 0.5 ms/tick warm                                                  | success |
| X4  | Double chest in a cluster                                                                         | Counted **once**                                                                   | success |
| X5  | Break a chest next to a link, put it back                                                         | Cluster recovers                                                                   | success |
| X6  | Client log after playing for a while                                                              | No `Missing model for variant`, no exceptions from `vstorage`                      | success |

---

## Notes / anything odd

```
clicking any of this mods blocks with armory in hand tries to place and breaks the armory, and chests so possibly containers

filter screen add #tag ... stays after switchung tab

in priority tab if you click a cluster it doesnt have a way to show its selected

items in armory dont survive a relog, they are gone, and the armory is empty

deposit breaks when armory is a network (priority over chests, doesnt go back to the chest if cant input) it doesnt accept blocks when used via terminal but by hand it accepts them

```
