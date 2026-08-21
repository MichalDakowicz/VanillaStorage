# Phase 4 — Manual Test Plan (part 2: Tool Links — remote workstations, XP banking, furnace feeding)

Same shape as every round before it: do the thing, expect exactly that, write what actually happened in
**Result**. `StationRulesTest` passes and the build is green, but **none of this has been in a running game
yet** — the block, its screen-side list, the XP bank and the feeder are all new.

This covers roadmap items **4.5–4.7**. Items 4.8–4.11 (Backpack Dock, Sophisticated, Jade/Curios) are not built.

**Setup**

1. Creative, and a working network: hub, a link on a chest cluster, a terminal, a trim run.
2. New in the creative tab: **Tool Link**. A **client restart is required** — new registry entry, model, recipe
   and loot table.
3. Have on hand: a furnace, a blast furnace, an anvil, a grindstone, an enchanting table, a crafting table, a
   campfire, a chest, a Config Card, coal, iron ore, and an enchanted item to grind.
4. `/vstorage graph` counts wiring by kind; the Hub screen's **Diagnostics** tab now has a **Workstations** row
   reading "n of m linked".

⚠ **The 64-block ceiling is a rule, not a bug.** A station further than 64 blocks from where you are standing
cannot be operated remotely at all — the row says "too far from here". OVERVIEW §4.10 records why.

---

## TA. The block places and behaves like ours (4.5)

| #   | Test                                                                    | Expected result                                                                          | Result |
| --- | ----------------------------------------------------------------------- | ---------------------------------------------------------------------------------------- | ------ |
| TA1 | Craft a Tool Link: iron block + amethyst block + Storage Chip           | One Tool Link                                                                             |        |
| TA2 | Place it against a trim run                                             | Joins the network; `/vstorage graph` counts it                                             |        |
| TA3 | Break it with a pickaxe                                                 | Breaks in about a second, drops itself, keeps its frame material                           |        |
| TA4 | Break one by hand                                                       | Slow, drops nothing — a pickaxe block like the hub                                         |        |
| TA5 | Sneak-scroll it                                                         | Frame material cycles                                                                      |        |
| TA6 | Right-click it holding a dye, with no Tuner                             | It reports what it adopted instead of painting — it has a click action, so painting needs the Tuner in the other hand |  |
| TA7 | Hold the Tuner and right-click it with a dye, then a plain block        | Dyes, then wears the block as a facade; sneak-right-click empty-handed strips it            |        |

## TB. Adoption: exactly one station, exactly one link (4.5)

| #   | Test                                                                            | Expected result                                                                    | Result |
| --- | ------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------- | ------ |
| TB1 | Place a Tool Link touching a furnace, then right-click it                       | "Linked to Furnace at x, y, z"                                                      |        |
| TB2 | Place one touching nothing but trims, then right-click it                       | "Nothing linkable beside this — a workstation has to have a screen"                  |        |
| TB3 | Place one touching only a **campfire**                                          | Same refusal: a campfire has no screen                                              |        |
| TB4 | Place one touching a furnace **and** an anvil, right-click, then reload the world and right-click again | Reports the same one of the two both times — the face order is fixed |  |
| TB5 | Put two Tool Links either side of one furnace and right-click each              | One reports the furnace; the other reports nothing linkable. §4.10 is strictly 1:1  |        |
| TB6 | Break the one that owns it                                                      | The other one now reports the furnace                                              |        |
| TB7 | Place a Tool Link against a **chest**                                           | It adopts it — a chest has a screen, and §4.10's rule is open-ended by design       |        |
| TB8 | Place a Tool Link against a **Storage Terminal**                                | Refused: our own network blocks are never stations                                 |        |
| TB9 | Mine the furnace a linked Tool Link had adopted, then right-click the link      | Reports nothing linkable, immediately — nothing was cached                          |        |

## TC. The Workstations view (4.5)

| #   | Test                                                                       | Expected result                                                                     | Result |
| --- | -------------------------------------------------------------------------- | ----------------------------------------------------------------------------------- | ------ |
| TC1 | Open a terminal on a network with no Tool Link                             | No **W** button beside the Craft toggle                                              |        |
| TC2 | Add a Tool Link to the network, with the terminal open                      | The **W** button appears within a second                                             |        |
| TC3 | Press **W**                                                               | A Workstations panel opens listing one row per Tool Link, with the station's icon, name and coordinates |  |
| TC4 | Have one Tool Link adopting nothing                                        | Its row reads "Tool Link with nothing beside it" and shows the **link's** position    |        |
| TC5 | Click a furnace row                                                        | The real furnace screen opens; its contents are the furnace's                         |        |
| TC6 | Put something in it, close, walk to the furnace                            | The item is really in that furnace                                                    |        |
| TC7 | Click a row for a station more than 64 blocks away                          | Row reads "… — too far from here" and the click does nothing                         |        |
| TC8 | Open an **enchanting table** remotely with bookshelves around it            | The level offers are the ones the bookshelves earn — it is the real block             |        |
| TC9 | Open an **anvil** remotely and rename something                             | Costs levels exactly as in person                                                     |        |
| TC10| Press Escape in the Workstations panel                                     | The panel closes; the terminal stays open                                             |        |
| TC11| Press **W**, then walk away from the terminal until it closes               | Terminal closes as usual; no error in the log                                         |        |
| TC12| Open a station remotely, then walk **towards** it and away again inside 64 blocks | Screen stays open the whole time                                              |        |
| TC13| Open a station remotely, then walk beyond 64 blocks from it                  | Screen closes itself, as any station's does when you walk away                        |        |
| TC14| Do TC5 from a **Wireless Terminal** while standing within 64 blocks of the station | Works the same                                                                |        |

## TD. XP banking (4.6)

| #   | Test                                                                        | Expected result                                                                    | Result |
| --- | --------------------------------------------------------------------------- | ---------------------------------------------------------------------------------- | ------ |
| TD1 | Open a linked **grindstone** remotely                                        | A **Claim XP: 0** button sits above the grindstone panel                            |        |
| TD2 | Disenchant something in it                                                   | No orbs reach you; the button's number goes up                                      |        |
| TD3 | Press the button                                                             | Your experience goes up by that amount; the button reads 0                           |        |
| TD4 | Disenchant, close the screen without claiming, reopen the station            | The button still shows the banked amount                                            |        |
| TD5 | **Reload the world**, reopen the station                                     | The banked amount is still there — it is saved with the level                        |        |
| TD6 | Bank some XP, then break the Tool Link                                       | Orbs pop out where the block stood, worth what was banked                           |        |
| TD7 | Bank past the cap (set `toolLink.xpBankCap` low, e.g. 10, to make this quick)| Actionbar says "XP bank full — claim it first", and the orbs stay at the station rather than vanishing |  |
| TD8 | Open a **chest** in person, by hand, after all of the above                  | No Claim XP button on it — the session ended with the station's screen               |        |
| TD9 | Walk to a linked grindstone and use it **in person**                          | Orbs behave exactly as vanilla; nothing is banked                                    |        |

## TE. Furnace feeding (4.7)

| #   | Test                                                                              | Expected result                                                              | Result |
| --- | --------------------------------------------------------------------------------- | ---------------------------------------------------------------------------- | ------ |
| TE1 | Right-click a Tool Link with a **blank** Config Card                               | "Read" message; the card now holds this link's (empty) feed list              |        |
| TE2 | Write a card at an Import Node with a filter of **coal + iron ore**, then right-click the Tool Link with it | "Written" message                                          |        |
| TE3 | Right-click the Tool Link empty-handed                                             | Reports the station, and a second line saying it is feeding 2 item types      |        |
| TE4 | Stock the network with coal and iron ore, and watch the furnace                    | Fuel and ore appear in it; iron ingots come back into the network            |        |
| TE5 | Check the terminal while it runs                                                   | Ingot count climbs; ore and coal counts fall                                  |        |
| TE6 | Empty the network of coal                                                          | The furnace burns out and nothing breaks                                      |        |
| TE7 | Set an item **reserve** on iron ore, then let it run                                | Feeding stops at the reserve — automation may not spend one (§5.3)            |        |
| TE8 | Sneak-right-click the Tool Link with the written card                               | Reads instead of writing, so a card can be re-pointed                        |        |
| TE9 | Write an **empty** filter to a feeding Tool Link                                    | Feeding stops; the empty-handed report no longer mentions feeding             |        |
| TE10| Feed a **blast furnace** and a **smoker** the same way                              | Both work — the moves are hopper-sided, not slot-numbered                     |        |
| TE11| **Reload the world** with a feed configured                                         | Feeding resumes on its own                                                    |        |
| TE12| Break the feeding Tool Link, place a new one in the same spot, right-click it        | It reports no feeding — a feed list does not survive its block                |        |
| TE13| Fill the network completely, then let a furnace finish smelting                     | The output stays in the furnace rather than being lost                        |        |
| TE14| Walk 200 blocks away and come back (`network.forceLoadChunks` on, the default)       | The furnace kept being fed while you were gone                               |        |
| TE15| With `network.forceLoadChunks` **off**, do the same                                 | Feeding stops while the chunk is unloaded and resumes when you return; nothing is lost |  |

## TF. Diagnostics and caps

| #   | Test                                                                     | Expected result                                                              | Result |
| --- | ------------------------------------------------------------------------ | ---------------------------------------------------------------------------- | ------ |
| TF1 | Hub screen → Diagnostics, with two Tool Links and one adopting nothing   | A **Workstations** row reading "1 of 2 linked", in the warning colour         |        |
| TF2 | Make both adopt something                                                | The row reads "2 of 2 linked" in the ok colour                                |        |
| TF3 | Remove every Tool Link                                                    | The row is gone rather than reading zero                                      |        |
| TF4 | Place more Tool Links than `toolLink.maxToolLinksPerNetwork` (default 12) | A gold warning naming the count and the cap; everything keeps working         |        |
| TF5 | Watch the Diagnostics scan cost while a feed runs                        | Unchanged within noise — feeding is not a scan                                |        |
