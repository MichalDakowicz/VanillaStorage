# Phase 1 — Manual Test Plan

Everything Phase 1 claims to do, written as _do this → expect exactly that_. Fill in the **Result**
column as you go: `OK`, or what actually happened. `?` where you did not get to it.

**Setup once before you start**

1. Creative mode, superflat or any world you do not mind building in.
2. `/gamerule doDaylightCycle false` — makes reading the actionbar easier.
3. Grab from the _Vanilla Storage_ creative tab: Storage Trim, Storage Link, Network Hub,
   Storage Terminal, Tuner, Storage Chip. Grab chests, barrels, shulker boxes, a furnace, and a
   few stacks of junk (cobble, iron ingots, sticks, dirt).
4. Commands used below: `/vstorage graph`, `/vstorage cluster <pos>`, `/vstorage index`,
   `/vstorage insert <pos> <item> <count>`, `/vstorage extract <pos> <item> <count>`.
   `<pos>` for insert/extract/cluster is **the Storage Link's position** unless said otherwise.

**Round 2 (after the fixes in `docs/PHASE1-BUGS.md`).** Four rows below now expect *different* behaviour than
round 1 did, because the behaviour itself was wrong rather than the implementation of it:

* **C1, C5** — the terminal now **opens** on a hubless or conflicted network and explains itself on screen.
  Same for the Hub screen. The actionbar hint on placement stays.
* **A3** — trim, link and hub are now mineable with any pickaxe and drop themselves.
* **J6** — `scanInterval` now genuinely paces a cluster's re-reads.
* **D4/I6** — the terminal says "Reading the network…" before its first packet instead of "Nothing stored yet".

**Reading conventions**

- "actionbar" = the one-line message above the hotbar, not chat.
- "chat" = a real chat line, stays in history.
- A **cluster** = all containers touching each other, face-to-face.
- A **network** = clusters + trims + hub + terminals, all connected.

---

## A. Blocks, placement, cosmetics (§3.2, §8, 1.9–1.15)

| #   | Test                                                                   | Expected result                                                                                                                               | Result                                                                                                               |
| --- | ---------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------- |
| A1  | Place a Storage Trim                                                   | Full solid block, occupies the whole cube, places like stone. No thin/multipart geometry, no connection arms                                  | success                                                                                                              |
| A2  | Place a trim in water / flow water onto it                             | It waterlogs — water stays in the block, no source is destroyed                                                                               | success                                                                                                              |
| A3  | Break each of the four blocks                                          | Each drops itself, one item, no dupes                                                                                                         | just the terminal dropps, all items dont have a correct tool attached to them to mine and are painfully slow to mine |
| A4  | Sneak + scroll while looking at a placed trim                          | Frame material cycles through 15 wood/stone variants, one per scroll notch. Scroll direction reverses direction of cycling                    | success                                                                                                              |
| A5  | Sneak + scroll while **not** looking at a VS block                     | Nothing happens to blocks; your hotbar slot changes as usual (gesture is not stolen)                                                          | success                                                                                                              |
| A6  | Cycle a trim to cherry, break it, look at the dropped item, replace it | It drops as **cherry** and places back as cherry — variant survives the round trip                                                            | doesnt drop cant check                                                                                               |
| A7  | Hover any VS item in inventory                                         | One-line description always visible **without** shift ("Storage Link — Puts a whole cluster of touching containers on the network.")          | success                                                                                                              |
| A8  | Hold shift on that tooltip                                             | A second line appears with the mechanics detail                                                                                               | success                                                                                                              |
| A9  | Look at block textures                                                 | Placeholder flat colours — ugly on purpose. Each block type has a distinct silhouette, each wood family a distinct base colour. **Not a bug** | success                                                                                                              |
| A10 | Check for purple/black checkerboard on any VS block                    | None. A missing model here would mean datagen regressed (`Missing model for variant` in the client log)                                       | success                                                                                                              |

---

## B. Clustering (§3.1, 1.10)

| #   | Test                                                                   | Expected result                                                                                                | Result                                                                                                                                                      |
| --- | ---------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------- |
| B1  | Place 4 chests in a row (touching), put a Storage Link against one end | Actionbar does **not** complain. `/vstorage cluster <linkpos>` reports **4 containers**                        | success                                                                                                                                                     |
| B2  | Place a Storage Link floating in the air, touching nothing             | Actionbar: "This link touches no container — place it against a chest or barrel"                               | success                                                                                                                                                     |
| B3  | Add a 5th chest to the end of the row                                  | `/vstorage cluster` now reports 5. No re-linking, no re-configuring                                            | reports correctly but if a chest directly against it is broken it updates to 0 but when replaced its still 0 doesnt update count then and breaks the system |
| B4  | Break a middle chest so the row splits                                 | Cluster shrinks to only the half the link still touches. The orphaned half disappears from the network         | success                                                                                                                                                     |
| B5  | Mix container types: chest + barrel + hopper + dropper touching        | All join one cluster — adjacency is the only rule                                                              | success                                                                                                                                                     |
| B6  | Place chests **diagonally** touching (corner only)                     | They are **separate** clusters — only shared faces count                                                       | success                                                                                                                                                     |
| B7  | Right-click a chest in the cluster with the **Tuner**                  | Actionbar: "Excluded from the network — this container no longer joins clusters". Container count drops by one | success                                                                                                                                                     |
| B8  | Exclude a chest **in the middle** of a row                             | The row splits into two clusters — an excluded container does not bridge its neighbours                        | success                                                                                                                                                     |
| B9  | Right-click the excluded chest with the Tuner again                    | "Included again — this container can join a cluster". Cluster re-merges                                        | success                                                                                                                                                     |
| B10 | Right-click a non-container (stone) with the Tuner                     | "Not a container — nothing to exclude here"                                                                    | success                                                                                                                                                     |
| B11 | Break and replace an excluded chest                                    | Exclusion is per-position and is gone with the block — a new chest there is included                           | success but i think it should return to base state if broken so exclusion doesnt stay                                                                       |
| B12 | Save, quit to title, re-enter world                                    | Exclusions **persist**. Cluster memberships re-derive correctly                                                | success                                                                                                                                                     |

---

## C. Network, hub, conflicts (§3.3, 1.6, 1.11)

| #   | Test                                                                   | Expected result                                                                                                                              | Result                                                                                    |
| --- | ---------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------- |
| C1  | Build link + trim run + terminal, **no hub**. Open the terminal        | Screen **opens** and is empty with: "No hub found — place a Network Hub and connect it with trims"                                            | screen doesnt open, just the actionbar                                                    |
| C2  | Place a link on a hubless network                                      | Actionbar: "No hub on this network — place a Network Hub and connect it with trims"                                                          | says it with and without the hub                                                          |
| C3  | Place a Network Hub touching the trim run                              | Network becomes ACTIVE. `/vstorage graph` shows 1 network, 1 hub, N nodes                                                                    | success                                                                                   |
| C4  | Place a **second** hub on the same trim run                            | Chat warning naming **both** hub positions: "2 hubs on one network (…) — a network needs exactly one." Fires the moment the second is placed | no chat warning but command reports error                                                 |
| C5  | Open a terminal on the conflicted network                              | Empty with: "Two hubs on this network — break one to bring it back". **No partial function** — nothing routes                                | doesnt open, action bar shows                                                             |
| C6  | Break one hub                                                          | Network works again immediately, no rescan command needed                                                                                    | success                                                                                   |
| C7  | Two hubs, then **cut the trim** between them instead of breaking a hub | Two separate networks, each with one hub, both healthy                                                                                       | success                                                                                   |
| C8  | `/vstorage graph` with two separate networks built                     | Reports 2 networks, each with its own node/hub/link/terminal counts                                                                          | success                                                                                   |
| C9  | Break a trim in the middle of a long run                               | Network splits. The half without the hub goes inert; the half with it keeps working                                                          | success                                                                                   |
| C10 | Rejoin it by replacing the trim                                        | Halves merge back into one network, same tick                                                                                                | success                                                                                   |
| C11 | **Swap a trim for a hub in place** (place hub in the trim's slot)      | Position stays in the graph and is now a hub. Nothing drops out of the network (this was a real bug — worth re-checking)                     | if i understand it right replacing and removing the previous hub works, and 2 hubs doesnt |
| C12 | Build a network, walk >8 chunks away so it unloads, come back          | Network intact, contents intact. No chunks were force-loaded                                                                                 | success                                                                                   |
| C13 | Terminal open while a cluster's chunk unloads                          | That cluster's items stay listed, **greyed**, tooltip "offline — chunk not loaded". They cannot be withdrawn                                 | success                                                                                   |
| C14 | Break the last link on a network                                       | Network keeps existing (wiring persists), just holds no storage                                                                              | success                                                                                   |
| C15 | Save/quit/reload with a built network                                  | Wiring, hub, terminals and exclusions all survive. Cluster membership re-derives on load                                                     | success                                                                                   |

---

## D. Terminal — viewing (§7, 1.26, 1.27)

| #   | Test                                                                                                             | Expected result                                                                                                    | Result                                                                      |
| --- | ---------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------ | --------------------------------------------------------------------------- |
| D1  | Fill chests with several item types, open the terminal                                                           | Every item in the network is listed with its total count, aggregated across all clusters                           | kind of success, double chests count items double so a stack turns into 128 |
| D2  | Open a terminal on a network with a hub but nothing stored                                                       | "Nothing stored yet — place a Storage Link against a chest"                                                        | success                                                                     |
| D3  | With the terminal open, have a friend / second window put items in a networked chest — or use `/setblock`/hopper | The new items appear within ~1 second (staggered diff scan, default 20-tick interval) without reopening            | success                                                                     |
| D4  | Terminal open, nothing changing in the network                                                                   | No visible flicker, no counts jittering. (Idle network sends no packets at all)                                    | success, but opening flashes nothing stored yet before loading items in     |
| D5  | Type text in the search box                                                                                      | Filters by item name as you type, instantly, no server lag dependence                                              | success                                                                     |
| D6  | Search `@minecraft`                                                                                              | Only items from that mod id remain                                                                                 | success                                                                     |
| D7  | Search `#logs` (any real tag)                                                                                    | Only items in that tag remain                                                                                      | success                                                                     |
| D8  | Search `!dirt`                                                                                                   | Everything **except** dirt                                                                                         | success                                                                     |
| D9  | Search `$tooltip`, `>64`, `>50%`, `*mending`                                                                     | **Not implemented in Phase 1** — these are 2.5. They should behave as plain text (match nothing) rather than crash | success                                                                     |
| D10 | Search something with no matches                                                                                 | "Nothing matches that search"                                                                                      | success                                                                     |
| D11 | Click the sort button repeatedly                                                                                 | Cycles Name / Count / Mod, and the direction toggle flips ascending/descending. List reorders immediately          | success                                                                     |
| D12 | Scroll the grid with the mouse wheel                                                                             | Scrolls row by row, stops at both ends, scrollbar tracks                                                           | success                                                                     |
| D13 | Hover an item                                                                                                    | Tooltip shows the item name and "%s stored" total                                                                  | success                                                                     |
| D14 | Press Esc while typing in the search box                                                                         | Screen closes (search box does not trap you)                                                                       | success                                                                     |
| D15 | Press E / your inventory key while the search box is focused                                                     | Types the letter instead of closing — search has focus priority except for Esc                                     | success                                                                     |
| D16 | Resize the terminal by dragging a corner                                                                         | **Not in Phase 1** — that is 2.4. Fixed size expected                                                              | success                                                                     |

---

## E. Terminal — withdraw and deposit (§7, 1.20, 1.21, 1.24, 1.25)

| #   | Test                                                                        | Expected result                                                                                  | Result                                                                             |
| --- | --------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------ | ---------------------------------------------------------------------------------- |
| E1  | Left-click an item cell                                                     | A full stack comes to your cursor                                                                | success                                                                            |
| E2  | Right-click an item cell                                                    | Half a stack (max/2) to your cursor                                                              | success                                                                            |
| E3  | Middle-click an item cell                                                   | A full max stack to your cursor                                                                  | success                                                                            |
| E4  | Shift-click an item cell                                                    | Goes straight into your inventory, not the cursor                                                | success                                                                            |
| E5  | Withdraw an item where the network holds **less** than a stack              | You get exactly what exists. Nothing is invented                                                 | success                                                                            |
| E6  | Shift-click to inventory when your inventory is **full**                    | The remainder is routed **back into the network** — nothing drops on the floor, nothing vanishes | success                                                                            |
| E7  | Pick a stack up from your inventory and click any item cell                 | The carried stack is **deposited** into the network by routing rules                             | success                                                                            |
| E8  | Carry a stack and click **empty grid space**                                | Also deposits — the only way to deposit into an empty network                                    | success                                                                            |
| E9  | Shift-click a stack in your own inventory panel                             | Deposited into the network                                                                       | success                                                                            |
| E10 | Deposit an item no cluster will accept (all filters reject it, or all full) | The stack **stays with you** — rejected, never voided                                            | no filter screen                                                                   |
| E11 | Press `Space` for quick deposit                                             | **Not in Phase 1** — that is 2.8. Nothing should happen                                          | lets begin that it would type the space becouse of autofocus and no unfocus search |
| E12 | Withdraw, then immediately reopen the terminal                              | Counts are already correct — our own operations update the index synchronously, no scan delay    | success                                                                            |

---

## F. Routing behaviour (§5.1, §5.2, §5.5, 1.20–1.23)

Build for this section: a **barrel cluster** and a **chest cluster** on the same network, plus a
shulker box cluster.

| #   | Test                                                                         | Expected result                                                                                                         | Result                                                                                                                                        |
| --- | ---------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------- |
| F1  | Put 1 iron ingot in the barrel cluster. Deposit 64 iron ingots via terminal  | **Top-up pass wins**: they go to the cluster that already holds iron, before any empty cluster is considered            | it looks to me that it drop the item into a chest on the cluster not exactly into the chest with the item, should match inventory not cluster |
| F2  | Deposit an item no cluster holds yet                                         | Pass 2 — goes to the highest insert-priority cluster with a free slot                                                   | success                                                                                                                                       |
| F3  | Two equally-good target clusters, deposit repeatedly                         | Always the **same** one until it fills. No alternating/flapping between targets                                         | fail, switches on terminal reopen                                                                                                             |
| F4  | Fill one cluster to the last slot, keep depositing                           | Spills to the next cluster only when the first is genuinely full ("fill up, don't smear")                               | success                                                                                                                                       |
| F5  | Add a shulker box cluster, deposit a common item                             | Shulker is **last** to be chosen — default −10 insert / −50 extract (archive, not working storage)                      | success                                                                                                                                       |
| F6  | Put a **furnace** in a cluster with fuel and ore in it                       | Furnace contents are **listed** in the terminal, but routing never inserts into or extracts from it. The coal stays put | success                                                                                                                                       |
| F7  | Extract an item that exists in both a full and a partial cluster             | Default CONSOLIDATE: **partial stacks first**, so storage self-tidies                                                   | fail, takes closest                                                                                                                           |
| F8  | `/vstorage insert <linkpos> minecraft:cobblestone 128`                       | Chat prints how much moved and via which clusters, step by step                                                         | success                                                                                                                                       |
| F9  | `/vstorage extract <linkpos> minecraft:cobblestone 500` when only 128 exist  | "Extracted 128 of 500" — partial fulfilment is reported honestly                                                        | success                                                                                                                                       |
| F10 | `/vstorage extract` an item the network does not hold                        | Extracted 0. **Nothing is invented**                                                                                    | success                                                                                                                                       |
| F11 | Set a cluster to Extract-only (Hub tab 2, right-click the row), then deposit | That cluster is never chosen as an insert target                                                                        | tabs are all empty                                                                                                                            |
| F12 | Set a cluster to Read-only, then withdraw an item only it holds              | Nothing comes out of it                                                                                                 | tabs are all empty                                                                                                                            |

---

## G. Hub screen (§6, 1.28–1.31)

| #   | Test                                                                | Expected result                                                                                                            | Result                                                                           |
| --- | ------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------- |
| G1  | Right-click the Network Hub                                         | Hub screen opens with a tab bar showing exactly three tabs: **Map, Priority, Reserves**. Tabs 3/5/6 are absent, not greyed | i see 5 2 with a code name and cycle mode on the middle, no content, no gray out |
| G2  | Tab 1 — Map, on a built network                                     | A 2D plan drawn from real world coordinates — the picture has the shape of the room you built                              |                                                                                  |
| G3  | Map: cluster node sizes                                             | Nodes are sized by slot count — a 40-chest wall draws bigger than one barrel                                               |                                                                                  |
| G4  | Map: click a cluster node                                           | It is selected/inspected; the inspector shows its item count, slots, priorities, container count                           |                                                                                  |
| G5  | Map: right-drag                                                     | Pans the map                                                                                                               |                                                                                  |
| G6  | Map on a network with >4,096 wiring blocks                          | Shows "Showing the first 4,096 wiring blocks" — honest truncation label                                                    |                                                                                  |
| G7  | Map on an empty network                                             | "Nothing on this network yet"                                                                                              |                                                                                  |
| G8  | Map with an offline cluster                                         | That node draws greyed                                                                                                     |                                                                                  |
| G9  | Tab 2 — Priority, with several clusters                             | A vertical ladder ordered by insert priority. Each row: container icon, item count, fill bar, mode chip, priorities        |                                                                                  |
| G10 | A row nobody has edited                                             | Its priority number draws **dimmer** — "20 because it is a drawer" vs "20 because you said so" are visibly different       |                                                                                  |
| G11 | Drag a row up the ladder                                            | The whole ladder renumbers in steps of five. The order you dropped it in is the order it keeps                             |                                                                                  |
| G12 | Right-click a ladder row                                            | Mode cycles in place: Both → Insert → Extract → Read-only → Both                                                           |                                                                                  |
| G13 | Shift-click several rows, then use the bulk mode button             | All selected rows change at once                                                                                           |                                                                                  |
| G14 | Close the hub, reopen it                                            | Every edit persisted. Priorities are not reset                                                                             |                                                                                  |
| G15 | Edit a cluster's priority, then **add a container** to that cluster | The setting survives — settings are keyed to the link, not the cluster shape                                               |                                                                                  |
| G16 | Tab 2 with no clusters                                              | "No clusters — place a Storage Link against a container"                                                                   |                                                                                  |
| G17 | Tab 4 — Reserves, click an item in **your own inventory**           | It is added to the reserve table at one max stack                                                                          |                                                                                  |
| G18 | Reserves: click the +/− steppers                                    | Reserve changes by 1 per click                                                                                             |                                                                                  |
| G19 | Reserves: shift-click the steppers                                  | Changes by 64 per click                                                                                                    |                                                                                  |
| G20 | Reserves: right-click a reserve row                                 | Reserve cleared (removed from the table)                                                                                   |                                                                                  |
| G21 | Reserve row display                                                 | Shows the floor beside what is actually held — "128 reserved" next to "1,024 held"                                         |                                                                                  |
| G22 | Reserves tab, empty                                                 | "No reserves — click an item in your inventory to add one"                                                                 |                                                                                  |
| G23 | Hub screen on a conflicted (2-hub) network                          | Refuses to be useful / states the conflict rather than half-working                                                        |                                                                                  |

---

## H. Reserves in practice (§5.3, 1.24)

| #   | Test                                                                  | Expected result                                                                                                                  | Result |
| --- | --------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------- | ------ |
| H1  | Set a reserve of 128 iron ingots with 200 in the network. Withdraw 32 | Goes through silently — still above the floor                                                                                    |        |
| H2  | Withdraw enough to cross below 128                                    | Confirmation dialog: "This takes … below your reserve of 128, and would leave …" with "Enter to withdraw anyway · Esc to cancel" |        |
| H3  | Press Enter on that dialog                                            | Withdrawal proceeds with the exact amount shown                                                                                  |        |
| H4  | Press Esc, or click anywhere else                                     | Cancelled. **Nothing** was withdrawn                                                                                             |        |
| H5  | Terminal item row for a reserved item                                 | Shows a dimmed sub-count: total plus "%s reserved"                                                                               |        |
| H6  | Set a reserve larger than what is held                                | No crash; withdrawal of anything at all prompts                                                                                  |        |
| H7  | Reserves after a world reload                                         | Persist                                                                                                                          |        |

---

## I. Performance and diagnostics (§10, 1.8, 1.19)

| #   | Test                                                                                  | Expected result                                                                                               | Result                                                      |
| --- | ------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------- |
| I1  | `/vstorage index` on a built network                                                  | Prints clusters tracked, scans, changes, and **ms/tick**. Warm reading should be well under **0.5 ms**        | success                                                     |
| I2  | Run `/vstorage index` twice — once right after loading the world, once a minute later | The **first** reading is ~10× higher (class loading, capability resolution). The second is the real one       | success                                                     |
| I3  | Build ~16 separate clusters, check `/vstorage index` again                            | Per-tick cost does **not** grow proportionally — it is capped by `maxScansPerTick`                            | success                                                     |
| I4  | Break a big wall of trims with one explosion / rapid mining                           | No stutter. Neighbour updates coalesce into one rebuild per tick, not one per block                           | success, also drops when blown up but not when mined        |
| I5  | Open a terminal on a large network and stand still                                    | Server tick time (F3) does not visibly rise. Idle network with an open terminal costs one comparison per tick | success                                                     |
| I6  | Terminal open-to-interactive time                                                     | Under ~100 ms — it opens already populated, not blank-then-fill                                               | blank then fill, flashes empty with info for a split second |
| I7  | Typing in search on a big network                                                     | Instant regardless of tick rate — filtering runs client-side                                                  | success                                                     |
| I8  | Place a chest against a 40-chest wall                                                 | No perceptible hitch — one cluster is touched, not the network                                                | success                                                     |

---

## J. Config (§13.6, 1.19, 0.8)

Config file: `run/config/vstorage-server.toml`. Edit, then reload the world.

| #   | Test                                                                  | Expected result                                                                                                                           | Result                                                                                                              |
| --- | --------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------- |
| J1  | `strict.noAutoClustering = true`                                      | Containers no longer flood-fill into clusters — a link adopts only the container it touches                                               | success, but fails with double chests, has the double count glich but doesnt count the second half as the container |
| J2  | `strict.noTopUpPass = true`                                           | F1's behaviour inverts: deposits go by raw priority, ignoring which cluster already holds the item                                        | success                                                                                                             |
| J3  | `strict.noContainerDefaults = true`                                   | Shulkers/barrels/etc. all start at 0/0 instead of their tag-driven defaults                                                               | success                                                                                                             |
| J4  | `network.maxClustersPerNetwork` lowered to 2, then place a third link | Chat warning: "%s clusters on this network — this server's soft cap is %s. Nothing has stopped working…" It is a **warning**, not a block | doesnt warn still works fully                                                                                       |
| J5  | `network.colorSegregation`                                            | **Not in Phase 1** — that is 2.12. Setting it should do nothing yet                                                                       | success                                                                                                             |
| J6  | `performance.scanInterval` raised to 200                              | External chest changes take visibly longer to appear in an open terminal                                                                  | dont think so                                                                                                       |
| J7  | `performance.maxScansPerTick` set to 1                                | Still correct, just slower to notice external changes. Never wrong, only late                                                             | success                                                                                                             |

---

## K. JEI integration (§9.3, 1.33 — partial)

Only run if JEI is loaded (it is a compile-time soft dep; the dev client may or may not have it).

| #   | Test                                                     | Expected result                                                                                                 | Result |
| --- | -------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------- | ------ |
| K1  | Hover a terminal grid cell, press JEI's recipe key (`R`) | JEI opens the recipe for **that** item — ingredient-under-mouse works even though the grid is not made of slots |        |
| K2  | Press JEI's uses key (`U`) over a cell                   | JEI shows uses for that item                                                                                    |        |
| K3  | Type in the terminal search box                          | JEI's own search syncs to it                                                                                    |        |
| K4  | Type in JEI's search box                                 | The terminal's search syncs back                                                                                |        |
| K5  | JEI recipe transfer (`+` button into a crafting grid)    | **Not in Phase 1** — there is no crafting grid until 3.6. Expected absent, not broken                           |        |
| K6  | Run without JEI installed                                | Everything else works identically. No crash, no missing-class error in the log                                  |        |

dev doesnt have it

---

## L. Regression sweep (things that broke before)

| #   | Test                                                                     | Expected result                                                                          | Result                                                                                                                   |
| --- | ------------------------------------------------------------------------ | ---------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------ |
| L1  | Client log, filter for `Missing model for variant`                       | Zero hits. Any hit means the two data generators are fighting over `src/generated` again | success                                                                                                                  |
| L2  | Break a wood-variant terminal/trim/link/hub of a non-oak variant         | Drops the **same** variant it was                                                        | doesnt drop when mined, but blown up item preserves nbt data so places with correct variant item looks like base in hand |
| L3  | Place block A, break block B in the same tick, same region               | Graph stays correct either way — no dependence on hook order                             | success                                                                                                                  |
| L4  | `/vstorage graph` after heavy building and breaking                      | Node counts match what is actually in the world                                          | success                                                                                                                  |
| L5  | Two players both with a terminal open on the same network, one withdraws | The other's terminal updates                                                             | cant test                                                                                                                |

---

## Notes / anything odd

Write anything here that did not fit a row — crashes, log spam, "looked wrong but I am not sure":

```

links always return no hub on network

removing a chest next to a link breaks its cluster even after replacing the chest

all screens are empty in the hub

links need to be placed after chests they dont count inventories when placed first

```
