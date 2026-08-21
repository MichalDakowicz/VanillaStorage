# Phase 3 — Manual Test Plan (part 1: automation, crafting and the planner)

Same shape as the earlier rounds: do the thing, expect exactly that, write what actually happened in
**Result**. Everything here compiles and the unit tests pass, but **none of it has been in a running game
yet** — this is the round that finds out.

This covers roadmap items **3.1–3.10**. The rest of Phase 3 — 3.11–3.15, the Salvage Bench, its three-pane
screen, the craft-then-salvage invariant test, `vstorage:uncraft` and salvage automation — **is built now** and
has its own plan in `PHASE3-TEST-PLAN-SALVAGE.md`. It is deliberately not folded in here: this document is
part-way through being used, and moving its rows would invalidate the results already written in it.

**Setup**

1. Creative, and a world you do not mind building in. Keep the Phase 2 network.
2. New blocks and items in the creative tab: **Import Node**, **Export Node**, **Stock Node**,
   **Config Card**, **Crafting Terminal**, **Artisan Bench**, and the five upgrades
   (**Sub-recipe**, **Substitution**, **Speed**, **Bulk**, **Workstation**).
3. Have on hand: a few chests and barrels to point nodes at, a furnace, levers and buttons, a comparator, a
   stack each of iron ingots / logs / cobblestone, coal, and some damaged or enchanted gear. For the planner,
   at one point put **only birch logs** in the network and nothing else woody.
4. A **restart of the dev client is required** — none of these blocks existed in the session you were testing
   Phase 2 in.

---

## AA. Placing a node (3.1–3.3)

| #   | Test                                             | Expected result                                                                            | Result                                         |
| --- | ------------------------------------------------ | ------------------------------------------------------------------------------------------ | ---------------------------------------------- |
| AA1 | Place an Import Node against the side of a chest | It faces **into** the chest — the front (the funnel) is against the chest's face           | the funnel is always on the underside          |
| AA2 | Place one on top of a chest, and one underneath  | Faces down and up respectively; the model is rotated, not flat                             |                                                |
| AA3 | Place a node touching no network at all          | Actionbar hint, the same one a stranded terminal gives                                     | success                                        |
| AA4 | Sneak-scroll a placed node                       | Frame material cycles like every other block of ours                                       | success                                        |
| AA5 | Right-click it with a dye, then with a block     | Dyes; then wears the block as a facade, and sneak-right-click with an empty hand strips it | success, takes the dye but doesnt change color |
| AA6 | Break it                                         | Drops itself, keeping its wood variant. No settings survive on the item                    | success                                        |
| AA7 | `/vstorage graph` with nodes placed              | They are part of the network, like terminals are                                           | success                                        |

## AB. Import Node (3.1)

| #   | Test                                                           | Expected result                                                             | Result                         |
| --- | -------------------------------------------------------------- | --------------------------------------------------------------------------- | ------------------------------ |
| AB1 | Import Node against a chest with mixed items, network attached | Items move into the network, roughly 8 every 8 ticks                        | they dont move into the system |
| AB2 | Open its screen (right-click, empty hand)                      | "Nothing listed — takes everything", in grey                                | success                        |
| AB3 | Click an iron ingot in your inventory, then refill the chest   | Only iron ingots are taken; everything else is left                         | ui works but doesnt pull still |
| AB4 | Type `#logs`, Enter                                            | A `#logs` row appears; every log type is now taken                          | success                        |
| AB5 | Click the `Whitelist` line                                     | Becomes `Blacklist` in amber; the listed items are now the ones left behind | success                        |
| AB6 | Point a node at a chest and fill the network completely        | The chest keeps its items — nothing is voided (§5.6)                        | cant check                     |
| AB7 | Unload the chest's chunk                                       | The node does nothing at all, and does not load the chunk                   | cant check                     |
| AB8 | Point a node at a **furnace**                                  | Nothing is taken from the fuel or input slots (read-only by default, §4.2)  | cant check                     |

## AC. Export Node (3.2)

| #   | Test                                                         | Expected result                                                              | Result     |
| --- | ------------------------------------------------------------ | ---------------------------------------------------------------------------- | ---------- |
| AC1 | Export Node against an empty chest, nothing listed           | **Nothing moves**, and the screen says so in amber                           | success    |
| AC2 | List cobblestone                                             | Cobblestone starts arriving in the chest, ~8 per 8 ticks                     | fail       |
| AC3 | Fill the chest completely                                    | Movement stops; nothing is dropped or destroyed                              | cant check |
| AC4 | Set an item reserve of 64 cobblestone in the Hub, then watch | Export stops with 64 left on the network — automation never breaks a reserve | cant check |
| AC5 | List `#logs` with several wood types stored                  | All of them are exported, not just the first                                 | cant check |
| AC6 | Add a second listed item and turn **Round-robin** on         | Both items move; neither is drained to the bottom first                      | cant check |
| AC7 | Turn Round-robin off (`First match`)                         | The first listed item is drained before the second starts                    | cant check |
| AC8 | Switch the filter to Blacklist with cobblestone listed       | Everything **except** cobblestone is exported                                | cant check |

## AD. Stock Node (3.3)

| #   | Test                                                            | Expected result                                                           | Result        |
| --- | --------------------------------------------------------------- | ------------------------------------------------------------------------- | ------------- |
| AD1 | Stock Node at a chest, list iron ingots, leave the amount at 64 | The chest fills to exactly 64 iron ingots and stops                       | doesnt fill   |
| AD2 | Take 20 out of the chest by hand                                | It refills back to 64                                                     | doesnt refill |
| AD3 | Put 200 in by hand                                              | Nothing is taken back out — a Stock Node is a floor, not a level          | success       |
| AD4 | Press − and + on the amount                                     | Moves by 16; shift-click moves by 1                                       | success       |
| AD5 | Drive the amount as high as it will go                          | Clamps at 1,728, and the screen shows the clamped value rather than yours | success       |
| AD6 | Look for a whitelist/blacklist line on a Stock Node             | There is none — it says "Keep these stocked" instead                      | success       |
| AD7 | Add a `#logs` entry to a Stock Node                             | It is listed but does nothing; only item entries are stocked              | cant check    |
| AD8 | List two items and let it run                                   | Both reach their amount                                                   | doesnt work   |

## AE. Redstone modes (3.4)

| #   | Test                                                        | Expected result                                                       | Result     |
| --- | ----------------------------------------------------------- | --------------------------------------------------------------------- | ---------- |
| AE1 | Click the Redstone button repeatedly                        | Always → While powered → While unpowered → One per pulse → Always     | success    |
| AE2 | `While powered`, no signal                                  | Nothing moves. Add a lever and switch it on: it runs                  | cant check |
| AE3 | `While unpowered`                                           | The exact opposite — a lever now pauses the line                      | cant check |
| AE4 | `One per pulse`, press a button once                        | **One** operation happens, then it stops                              | cant check |
| AE5 | `One per pulse` with the lever left on                      | Still one operation, not a continuous run                             | cant check |
| AE6 | `While powered`, reload the world with the lever already on | It keeps running — the signal is sampled on load, not only on change  | cant check |
| AE7 | Reload the world with any mode set                          | The mode, the filter, the round-robin flag and the amount all persist | success    |

## AF. Config Card (3.5)

| #   | Test                                                                  | Expected result                                                          | Result  |
| --- | --------------------------------------------------------------------- | ------------------------------------------------------------------------ | ------- |
| AF1 | Right-click a configured node with a blank card                       | "Card written from this node" on the actionbar                           | success |
| AF2 | Read the card's tooltip                                               | Says what it does; shift shows the detail line                           | success |
| AF3 | Right-click a second, unconfigured node with the written card         | "Node set from this card" — filter, mode, round-robin, amount all copied | success |
| AF4 | Sneak-right-click a third node with the written card                  | Reads that node instead, overwriting the card                            | success |
| AF5 | Write a card at an **Import** Node and apply it to an **Export** Node | It applies — the setup is the same record whichever kind wrote it        | success |
| AF6 | Craft the card recipe                                                 | 4 paper + a Storage Chip gives four cards                                | success |

## AG. Crafting Terminal (3.6)

| #    | Test                                                              | Expected result                                                                 | Result                                                                                                                     |
| ---- | ----------------------------------------------------------------- | ------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------- |
| AG1  | Craft one: Storage Terminal + crafting table + one plank          | Gives a Crafting Terminal whose frame matches the plank you used                | success                                                                                                                    |
| AG2  | Place and open it                                                 | The terminal you know, with a 3×3 and a result slot under the item grid         | crafing terminal doesnt always find items on place, had to place a standard terminal and open it before it started working |
| AG3  | Compare its panel with a plain terminal's                         | Taller by exactly the crafting section; nothing overlaps, no slot hangs off     | success                                                                                                                    |
| AG4  | Resize it by the grip                                             | Works as before, and the crafting section moves with the grid                   | success                                                                                                                    |
| AG5  | Put a full stack of planks in one grid slot and take the result   | Crafts, and the slot **refills from the network** if the network has planks     | success                                                                                                                    |
| AG6  | Craft something with two different ingredients repeatedly         | Both slots keep refilling                                                       | success                                                                                                                    |
| AG7  | Shift-click the result                                            | Crafts repeatedly until the materials or your inventory run out (max 64)        | success                                                                                                                    |
| AG8  | Shift-click the result with a full inventory                      | Stops rather than dropping a pile at your feet                                  | success, but also should place the excess if can craft into the inventory                                                  |
| AG9  | Close the screen with items left in the grid                      | They go **into the network**, not onto the floor                                | success, but actually make them stick in the crafting grid like a container, remember to keep its inventory on reload      |
| AG10 | Reopen it                                                         | The grid is empty — a workbench, not a chest                                    | success, but needs changeing as said above                                                                                 |
| AG11 | Craft something with a bucket in the recipe (cake, mushroom stew) | The empty bucket comes back into the grid and is **not** replaced by a full one | success                                                                                                                    |
| AG12 | Shift-right-click an item in your own inventory                   | Still pins it (amber corner)                                                    | success                                                                                                                    |
| AG13 | Shift-right-click an item in one of the nine crafting slots       | Nothing is pinned, and the click is not swallowed                               | goes back to the terminal, so success                                                                                      |
| AG14 | Shift-click an item from your inventory                           | Still deposits into the network, as in a plain terminal                         | success                                                                                                                    |

## AH. JEI recipe transfer (3.6, §9.3)

| #   | Test                                                                        | Expected result                                                              | Result                                                                                                                                                                |
| --- | --------------------------------------------------------------------------- | ---------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| AH1 | In a Crafting Terminal, look up a recipe in JEI and press **+**             | The 3×3 fills from the network and your inventory                            | success                                                                                                                                                               |
| AH2 | Do the same in a **plain** Storage Terminal                                 | JEI says recipe transfer needs a Crafting Terminal                           | success                                                                                                                                                               |
| AH3 | Transfer a recipe you are missing one ingredient for                        | JEI marks **that slot** red, not the whole recipe, and the grid is untouched | marks but very wrongly, it doesnt go according to the recipe but slot by slot so if its a .## recipe and im lacking one it will be red on the second item not the 3rd |
| AH4 | Transfer a 2×2 recipe                                                       | It lands in the **top-left** of the 3×3                                      | success                                                                                                                                                               |
| AH5 | Transfer a shapeless recipe                                                 | Fills row by row and crafts                                                  | success                                                                                                                                                               |
| AH6 | Transfer a recipe using a tag ingredient (any planks) with two woods stored | Picks one that is actually in stock                                          | success                                                                                                                                                               |
| AH7 | Shift-press **+** (max transfer)                                            | Fills whole sets, never a partial one                                        | success                                                                                                                                                               |
| AH8 | Transfer with the ingredients only in your own inventory                    | Uses yours rather than pulling identical items out of the network            | success                                                                                                                                                               |

## AJ. Artisan Bench and upgrades (3.7, 3.10)

| #    | Test                                                       | Expected result                                                | Result                                                                                                                         |
| ---- | ---------------------------------------------------------- | -------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------ |
| AJ1  | Craft one: Crafting Terminal + iron block + 2 chips        | Gives an Artisan Bench                                         | success                                                                                                                        |
| AJ2  | Place it on the network and right-click                    | Four slots, and four summary lines below them                  | success, should be 5 slots for each upgrade even better if directly locked to them with a dim icon, for speed allow 3 inputted |
| AJ3  | Read the summary with nothing slotted                      | One step, 20 ticks, stops and asks, no queueing — all four dim | success, but overlays ui                                                                                                       |
| AJ4  | Slot a Sub-recipe Upgrade                                  | The depth line turns green and names a step count              | success                                                                                                                        |
| AJ5  | Slot a second Sub-recipe Upgrade                           | Refused — the slot will not take it                            | success                                                                                                                        |
| AJ6  | Slot one, then two, then three Speed Upgrades              | The step line reads 12, then 8, then 4 ticks                   | success                                                                                                                        |
| AJ7  | Try a fourth Speed Upgrade                                 | Refused                                                        | success                                                                                                                        |
| AJ8  | Try to put a Storage Chip or a plank in a slot             | Refused                                                        | successs                                                                                                                       |
| AJ9  | Shift-click an upgrade from your inventory, then out again | It goes into a slot, and comes back out                        | success                                                                                                                        |
| AJ10 | Point a hopper or an Import Node at the bench              | It cannot reach the upgrades — they are not an item capability | success                                                                                                                        |
| AJ11 | Break the bench with upgrades in it                        | The bench and all four upgrades drop                           | upgrades dont drop                                                                                                             |
| AJ12 | Reload the world                                           | The upgrades are still in the slots                            | success                                                                                                                        |

## AK. The planner (3.8)

| #    | Test                                                         | Expected result                                                    | Result                                                                                       |
| ---- | ------------------------------------------------------------ | ------------------------------------------------------------------ | -------------------------------------------------------------------------------------------- |
| AK1  | Open a terminal on a network with **no** bench               | No **C** button beside the keep-list letters                       | success                                                                                      |
| AK2  | Place a bench and watch the open terminal                    | The **C** button appears within about a second, with no reopening  | success                                                                                      |
| AK3  | Press **C**, then click an item in the grid                  | The planner opens over the grid with a title and a tree            | tries to do something but fails, and should work with jei not just items already in the grid |
| AK4  | Ask for something the network already holds                  | One green row, in stock                                            | doesnt go after working it out, also base number should be 1 not 64                          |
| AK5  | Ask for torches with coal and sticks stored, bench bare      | Amber root, green children, and a step count with a time           | cant test                                                                                    |
| AK6  | Same but with **planks** instead of sticks, bench still bare | A red row for sticks with a shortfall — a bare bench does one step | cant test                                                                                    |
| AK7  | Slot a Sub-recipe Upgrade and ask again                      | The sticks row goes amber and grows a planks child                 | cant test                                                                                    |
| AK8  | Click the header's minus and plus                            | The amount moves by 8 and the tree re-plans each time              | success, by one step also needed                                                             |
| AK9  | Shift-click plus                                             | Moves by 64                                                        | success                                                                                      |
| AK10 | Ask for planks with **only birch logs** stored               | It plans from birch rather than showing a red row for oak          | you would need to ask as a subrecipe for a #planks                                           |
| AK11 | Look at a row for an item with several recipes               | Small item chips at the right-hand end; the chosen one is boxed    | cant test                                                                                    |
| AK12 | Click a chip                                                 | The tree re-plans down that path                                   | cant test                                                                                    |
| AK13 | Close the planner and ask the same question again            | The chip you chose is still the chosen one                         | cant test                                                                                    |
| AK14 | Click the boxed chip                                         | The preference clears and the planner decides for itself again     | cant test                                                                                    |
| AK15 | Ask for something with no recipe and none stored             | It says there is no way to make it, or shows one red row           | cant test                                                                                    |
| AK16 | Ask for something with an enormous tree                      | Either a plan or "Too many steps to plan" — never a hang           | cant test                                                                                    |
| AK17 | Scroll the tree                                              | The list scrolls; the header and footer stay put                   | cant test                                                                                    |
| AK18 | Press **Esc** with the planner open                          | The planner closes and the terminal stays open                     | success                                                                                      |
| AK19 | Click outside the planner panel                              | Cancels, rather than reaching the grid behind it                   | success                                                                                      |
| AK20 | Turn **C** off                                               | Clicking the grid withdraws again                                  | success                                                                                      |
| AK21 | Break the bench with the terminal open                       | The **C** button goes and craft mode turns itself off              | success                                                                                      |

## AL. Running a job (3.9)

| #    | Test                                                          | Expected result                                                                 | Result |
| ---- | ------------------------------------------------------------- | ------------------------------------------------------------------------------- | ------ |
| AL1  | Plan 64 torches with the materials stored, press Craft        | Actionbar says it started, and torches appear in the network over a few seconds |        |
| AL2  | Watch the terminal while it runs                              | Ingredients go down, results go up, nothing on the floor                        |        |
| AL3  | Slot a Speed Upgrade **while** a job runs                     | The rest of that job speeds up                                                  |        |
| AL4  | Plan a multi-step job (torches from planks)                   | Planks, then sticks, then torches — never a torch before its stick              |        |
| AL5  | Take the ingredients out of the network mid-job               | It stalls, then gives up and says so; nothing is destroyed                      |        |
| AL6  | Press Craft on a plan with a red row                          | Refused, and it says something is missing                                       |        |
| AL7  | Set a reserve on an ingredient, then plan a job that needs it | The Craft button says how many reserved items it would use                      |        |
| AL8  | Press it once                                                 | It asks for confirmation and queues nothing                                     |        |
| AL9  | Press it again                                                | The job runs, taking the reserve                                                |        |
| AL10 | Queue jobs up to the cap (8 by default)                       | It refuses the ninth and says why                                               |        |
| AL11 | Break the bench with a job running                            | The job stops                                                                   |        |
| AL12 | Walk far away with a job running and a Bulk Upgrade slotted   | It keeps going and finishes                                                     |        |
| AL13 | Craft something with a bucket in the recipe                   | The empty bucket comes back into the network                                    |        |
| AL14 | Fill the network completely, then let a job finish            | The result lands on the floor at the bench rather than vanishing                |        |
| AL15 | Run `/reload` with a job in flight                            | The job stops rather than crafting the wrong thing                              |        |

## AM. Manual (11)

| #   | Test                                     | Expected result                                                                                  | Result                     |
| --- | ---------------------------------------- | ------------------------------------------------------------------------------------------------ | -------------------------- |
| AM1 | Open the Storage Manual and page through | **Thirteen** chapters, including "Import, Export and Stock Nodes" and "Crafting and the planner" | success                    |
| AM2 | Read both new chapters                   | Real instructions, matching what the blocks actually do                                          | success, but they overflow |

## AN. Performance and regression

| #   | Test                                                           | Expected result                                               | Result     |
| --- | -------------------------------------------------------------- | ------------------------------------------------------------- | ---------- |
| AN1 | `/vstorage index` with twenty nodes running                    | Still well under 0.5 ms/tick warm                             | success    |
| AN2 | F3 tick time with twenty idle nodes (no network, or no filter) | No measurable cost — a node that cannot act checks one number | success    |
| AN3 | An Export Node with a `#logs` filter, watched for a minute     | Steady; it does not re-read the whole network every operation | cant check |
| AN4 | Everything in `PHASE2-TEST-PLAN.md` section X                  | Still true                                                    | success    |
| AN5 | `/vstorage index` while three crafting jobs run                | Still well under 0.5 ms/tick warm                             | cant test  |
| AN6 | Open a planner on a network holding thousands of item types    | The plan comes back in well under a second                    | cant test  |
| AN7 | Client log after playing for a while                           | No `Missing model for variant`, no exceptions from `vstorage` | success    |
| AN8 | F3 tick time with a bench and no jobs                          | No measurable cost — an empty job list is one check           | success    |

---

## Notes / anything odd

```

an x button near the crafting grid to clear the grid would be nice

changeing color and texture should be done while using a tool, not by hand, its hard to do anything with a block in your hand

entire crafting job process doesnt work

the monitor shows the number oposite side and on the oposite face of the block, it should be on the same side and face as the monitor yet the number is only visible from the back and the sprite hovers on the edge of the block not the monitor, left click gets a stack not one, shift click should get a stack, renders 2 sides of the texture, not optimal

i dont think you fixed most of the problems from the previous phase

```
