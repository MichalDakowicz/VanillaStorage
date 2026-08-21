# Phase 4 — Manual Test Plan (part 3: Backpack Dock)

Same shape as every round before it: do the thing, expect exactly that, write what actually happened in
**Result**. The build is green and datagen is regenerated, but **none of this has been in a running game yet** —
the block, its block entity, the docked-item capability and the stocking press are all new.

This covers roadmap item **4.8**. Items 4.9–4.11 (Sophisticated Core spike, limited-barrel drawer semantics,
Jade/Curios) are not built.

**Setup**

1. Creative, and a working network: hub, a link on a chest cluster, a terminal, a trim run.
2. New in the creative tab: **Backpack Dock**. A **client restart is required** — new registry entry, block
   entity, model, recipe and loot table.
3. Have on hand: a shulker box (empty and one with items in it), a bundle, a Config Card, a chest, a pickaxe or
   axe, and a stack each of two or three ordinary items (cobblestone, torches, bread) to stock with.
4. With Sophisticated Backpacks installed, use a backpack everywhere this plan says "shulker box"; the rule is
   the same one and the point of the rule is that neither is special-cased.
5. `/vstorage cluster <pos>` prints a cluster's membership and settings; the Hub screen's **Priority ladder**
   shows what a dock's cluster resolved to.

⚠ **A shulker box is a legitimate dockable item, not a loophole.** OVERVIEW §4.9 is open-ended by rule: what
makes an item dockable is that it exposes an item handler. A vanilla shulker box does, which is what lets this
plan be run with no third-party mod installed.

---

## DA. The block places and behaves like ours (4.8)

| #   | Test                                                                       | Expected result                                                               | Result |
| --- | -------------------------------------------------------------------------- | ----------------------------------------------------------------------------- | ------ |
| DA1 | Craft it: chest + Storage Chip + 2 leather + 3 planks (`LFL`/`FCF`/` K `)   | One Backpack Dock, frame material following the planks used                    |        |
| DA2 | Place it — note which way it faces                                         | The pack face points at you, like a terminal or a rack                         |        |
| DA3 | Break it with an axe, then by hand                                         | Both work; the axe is faster. Drops itself, keeping its frame material         |        |
| DA4 | Sneak-scroll a placed one                                                  | Frame material cycles                                                         |        |
| DA5 | Hover the item in the creative tab, then hold shift                        | One-line description always visible; shift adds the four gestures             |        |

## DB. Docking and retrieval (4.8)

| #   | Test                                                              | Expected result                                                                       | Result |
| --- | ----------------------------------------------------------------- | ------------------------------------------------------------------------------------- | ------ |
| DB1 | Right-click the dock with an **empty shulker box**                 | "Docked Shulker Box"; one box leaves your hand                                         |        |
| DB2 | Right-click it again with another shulker box                      | "Something is already docked here — sneak-right-click to take it back". Nothing is consumed |    |
| DB3 | Right-click it with a **cobblestone stack**                        | Nothing docks and nothing is consumed — cobblestone carries no inventory                |        |
| DB4 | Right-click it with a **bundle**                                   | Docks — a bundle carries an inventory, so the rule accepts it                           |        |
| DB5 | Sneak-right-click with an empty hand                               | "Took the pack back off the dock"; the pack is in your inventory with its contents intact |      |
| DB6 | Fill your inventory completely, then sneak-right-click a full dock | The pack drops on the floor rather than vanishing                                       |        |
| DB7 | Dock a shulker box **with items in it**, then break the dock       | The dock drops as an item **and** the shulker box drops beside it, contents intact       |        |
| DB8 | Dock a box, then reload the world (quit to title and re-enter)     | Still docked, still holding the same items. This is the row that catches missing serialization |    |

## DC. The docked pack is on the network (4.8, §5.5)

| #   | Test                                                                                   | Expected result                                                          | Result |
| --- | -------------------------------------------------------------------------------------- | ------------------------------------------------------------------------ | ------ |
| DC1 | Put the dock against a chest that a Storage Link has adopted, dock a box with 20 bread in it, open the terminal | The 20 bread are listed with everything else                |        |
| DC2 | Withdraw the bread from the terminal                                                    | Comes out of the docked box; the box's own screen shows it gone           |        |
| DC3 | Deposit 64 cobblestone from the terminal while the cluster's chests have room            | Lands in the chests, **not** in the pack — the dock is −20 insert         |        |
| DC4 | Fill every chest in the cluster, then deposit again                                      | Now it goes into the pack: −20 is a low priority, not a refusal          |        |
| DC5 | `/vstorage cluster <the chest's pos>` (or the ladder in the Hub screen)                  | Priority reads −20/−20 for a dock-only cluster; a mixed cluster keeps the better number |  |
| DC6 | Take the pack back out with the terminal open                                            | The pack's items leave the list; the rest of the cluster is unaffected    |        |
| DC7 | With the dock **empty**, check the chest wall it stands in is still one cluster           | Still one cluster. An empty dock contributes no slots but is not a wall   |        |
| DC8 | Take the pack out, fill it by hand, dock it again, check the terminal                    | Counts match what is in the pack                                          |        |

## DD. Stock from network (4.8, §4.9)

| #   | Test                                                                                             | Expected result                                                          | Result |
| --- | ------------------------------------------------------------------------------------------------ | ------------------------------------------------------------------------ | ------ |
| DD1 | Right-click the dock with an empty hand, nothing docked                                           | "Nothing docked — right-click with a backpack or a shulker box"           |        |
| DD2 | Dock a box, right-click with an empty hand, no Config Card written yet                            | "No stock list — write one with a Config Card"                            |        |
| DD3 | Write a stock list: set a Config Card at an **Export Node** with torches and bread on its filter, then right-click the dock with it | "Config card written" (the node's own message)          |        |
| DD4 | Right-click the dock with an empty hand, with torches and bread in the network                    | "Stocked n item(s) from the network"; the pack now holds them             |        |
| DD5 | Press it again immediately                                                                        | "Nothing to stock…" — the pack is already full of what was asked for      |        |
| DD6 | Empty the network of bread, keep torches, press again                                             | Takes only the torches; no error                                          |        |
| DD7 | Set a reserve of 64 torches in the Hub screen (tab 4) with exactly 64 in the network, then press   | Takes **no** torches: a reserve is a floor here, with no prompt           |        |
| DD8 | Write a card whose filter names only `#planks` (a tag, no explicit items), then press              | "Nothing to stock…" — only explicit item entries count (§4.7's rule)      |        |
| DD9 | Sneak-right-click the dock with the Config Card in hand                                            | Reads the dock's stock list onto the card (blank card reads either way)   |        |
| DD10| Put the dock on a network with **two hubs** (a conflict) and press                                  | "Not on an active network…" rather than silence                          |        |
| DD11| Put a dock in a cluster **no link has adopted** and press                                          | Same message. A dock is not a network node; something has to adopt it     |        |
| DD12| With a nearly full pack and a big stock list, press once and watch the floor                        | Nothing on the floor. Anything the pack refuses goes back to the network  |        |

## DE. The rest of the family

The dock is a container, not wiring, so — like the Armory Rack — it is **not** dyeable and **not** facadeable.
§8 lists what wears a facade and neither block is on it.

| #   | Test                                                        | Expected result                                                        | Result |
| --- | ----------------------------------------------------------- | ---------------------------------------------------------------------- | ------ |
| DE1 | Right-click a dock with a dye in hand                        | Nothing paints; the dye is not consumed                                |        |
| DE2 | Right-click it with a plain block (a facade attempt)         | Nothing is applied; the block is not consumed                          |        |
| DE3 | Hold the Tuner and look at a chest wall with a dock in the middle of it, once with a pack docked and once empty | Green outline covers the whole wall **including the dock** both times — the client reads the same cluster-member tag the server does |  |
| DE4 | Point Jade/WTHIT at it (if installed)                        | Nothing crashes. Dock-specific info is 4.11 and is not built           |        |

---

**Known not covered, deliberately:** Sophisticated Backpacks itself (its packs are the same rule and cannot be
tested here without the mod), "stock from network" as an automated behaviour (§4.9 asks for a press, and a timer
would be an Export Node), and any dock-specific Hub screen row (a dock is a container, so it appears in the
ladder as part of its cluster and has no screen of its own).
