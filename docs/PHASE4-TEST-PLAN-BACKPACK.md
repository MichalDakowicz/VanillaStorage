# Phase 4 — Manual Test Plan (part 4: Backpack Terminal Upgrade)

Same shape as every round before it: do the thing, expect exactly that, write what actually happened in
**Result**. The build is green and datagen is regenerated, but **none of this has been in a running game yet** —
the item, the upgrade wrapper, the strip's whole GUI and both payloads are new, and all of it is written against
an API read out of a jar rather than out of a running screen.

This covers roadmap item **4.9** and spike **S1**. Items 4.10–4.11 (limited-barrel drawer semantics,
Jade/Curios) are not built.

⚠ **This one cannot be tested in the dev client.** Sophisticated Core is a compile-only dependency on purpose,
so `gradlew runClient` has JEI and nothing else. Run `gradlew deployJar` (with the game **shut** — the task will
refuse if it thinks the game is running, and it is right to) and test in the Modrinth profile that has
Sophisticated Backpacks, Sophisticated Storage, Jade and Sodium.

**Setup**

1. Creative, and a working network: hub, a link on a chest cluster with a few hundred items in it, a terminal,
   a trim run. Put something worth searching for in it — logs, cobblestone, a few pickaxes.
2. New in the creative tab: **Backpack Terminal Upgrade**. A **client restart is required** — new registry
   entry, new data component, new model, new recipe, new tag.
3. Have on hand: a Sophisticated backpack (any tier), a Sophisticated storage block (barrel or chest) with an
   upgrade slot, a Storage Chip, an amethyst shard, an upgrade base, and a stack or two of junk to deposit.
4. A Resonator on the network makes the strip work away from the hub; without one, stand next to the hub.

---

## UA. The item exists and says what it is (4.9)

| #   | Test                                                                            | Expected result                                                                                              | Result |
| --- | ------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------ | ------ |
| UA1 | Find it in the creative tab                                                     | **Backpack Terminal Upgrade**, with a texture (a leather-brown card around a lit screen), not a missing-model cube | |
| UA2 | Hover it, then hold shift                                                       | One-line description always visible; shift adds how to link and use it                                        |        |
| UA3 | Hover an unlinked one                                                           | An extra grey line: "Not linked — right-click a Network Hub"                                                  |        |
| UA4 | Craft it: upgrade base + Storage Chip + amethyst shard, shapeless               | One upgrade. Works with either Sophisticated module's upgrade base                                            |        |
| UA5 | Look it up in JEI                                                               | The recipe is listed, with the upgrade-base tag showing whichever bases are installed                          |        |

## UB. Linking (4.9, §4.11)

| #   | Test                                                              | Expected result                                                                     | Result |
| --- | ----------------------------------------------------------------- | ------------------------------------------------------------------------------------ | ------ |
| UB1 | Right-click the Network Hub holding the upgrade                   | Actionbar: "Linked to the hub at x, y, z". The hub screen does **not** open           |        |
| UB2 | Hover the upgrade now                                             | "Linked to the hub at x, y, z"                                                       |        |
| UB3 | Right-click a chest, a trim, a terminal holding it                | Nothing happens; those blocks behave normally                                        |        |
| UB4 | Right-click a *second* hub on a different network                 | Relinks to that one — the tooltip follows                                            |        |

## UC. The strip appears and draws (4.9, §9.1)

| #   | Test                                                                              | Expected result                                                                                     | Result |
| --- | --------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------- | ------ |
| UC1 | Slot the linked upgrade into a backpack's upgrade slots, open the backpack        | A new tab appears on the **right** edge of the backpack screen, with the upgrade's icon               |        |
| UC2 | Click the tab                                                                     | It flies out into a panel: a search box, a column of items, three buttons under it                     |        |
| UC3 | Read the item column                                                              | The network's contents, most-held first, with counts. Not empty, not "Reading the network…" forever    |        |
| UC4 | Hover the tab icon while closed                                                   | Tooltip "The network, beside your pack"                                                                |        |
| UC5 | Hover an item in the column                                                       | Its name, then "N stored"; a reserved item also shows its reserve                                      |        |
| UC6 | Scroll the mouse wheel over the column                                            | The list scrolls; it stops at both ends rather than scrolling into blank space                         |        |
| UC7 | Put the same upgrade in a Sophisticated **storage block** (barrel/chest) instead  | Same tab, same strip. The integration is Core's, so both work                                          |        |
| UC8 | Add a **second** Backpack Terminal Upgrade to one pack                            | Accepted, and redundant — two tabs showing the same network. Not forbidden; see the item's LIMIT comment |        |

## UD. Search and grouping (4.9, §7, §4.13)

| #   | Test                                                          | Expected result                                                                         | Result |
| --- | ------------------------------------------------------------- | ----------------------------------------------------------------------------------------- | ------ |
| UD1 | Click the search box and type `cobble`                        | Typing works at all, and the column filters as you type                                   |        |
| UD2 | Type `@minecraft`                                             | Only vanilla items                                                                        |        |
| UD3 | Type `#logs`                                                  | Only logs                                                                                 |        |
| UD4 | Type `>64`                                                    | Only items the network holds more than 64 of                                              |        |
| UD5 | Put a dozen damaged pickaxes into the network, clear the search | One row with a corner marker, reading twelve, rather than twelve rows                     |        |
| UD6 | Click that row                                                | It expands in place into the individual pickaxes; clicking again collapses it              |        |
| UD7 | Clear the search box                                          | The full list comes back                                                                  |        |

## UE. Withdrawing and depositing (4.9, §5.6)

| #   | Test                                                                    | Expected result                                                                                | Result |
| --- | ----------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------ | ------ |
| UE1 | Left-click an item in the column                                        | A stack arrives in your **inventory** (not the pack, not the cursor). The count drops             |        |
| UE2 | Right-click an item                                                     | Half a stack                                                                                     |        |
| UE3 | Fill your inventory completely, then left-click an item                 | Nothing is lost: what does not fit goes back into the network                                     |        |
| UE4 | Pick a stack up onto the cursor, then click any item in the column      | The carried stack is deposited into the network instead of a withdrawal happening                 |        |
| UE5 | Left-click an item whose count is only in an unloaded chunk (greyed)    | Nothing happens; the row stays marked                                                             |        |
| UE6 | Withdraw, then close and reopen the pack                                | Counts are right — the strip is not showing a stale list                                          |        |

## UF. Quick deposit and the memory slots (4.9, §7, §9.1)

| #   | Test                                                                                             | Expected result                                                                                       | Result |
| --- | ------------------------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------------- | ------ |
| UF1 | Put junk in the backpack, press the **hopper** button                                            | The pack empties into the network; barrel-close sound plays                                            |        |
| UF2 | Set a **memory slot** in the pack (Sophisticated's own settings tab) holding torches, refill it, press the button | The torches in the memory slot **stay**; everything else goes                                  |        |
| UF3 | Pin an item in the terminal's keep list, put it in the pack, press the button                    | The pinned item stays in the pack too                                                                  |        |
| UF4 | Hold **shift** and press the button                                                              | Your own inventory empties instead, minus hotbar/offhand/armour per your keep-list toggles              |        |
| UF5 | Hover the button                                                                                 | Two lines: what it does, and what shift does                                                            |        |
| UF6 | Press it with an empty pack                                                                      | Nothing happens; no sound, no error                                                                     |        |

## UG. Reach, and saying why not (4.9, §4.11)

| #   | Test                                                                              | Expected result                                                                                   | Result |
| --- | --------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------- | ------ |
| UG1 | Open the pack with a linked upgrade and **no Resonator** on the network, standing far away | The column greys with "no emitter" wording rather than showing an empty list                |        |
| UG2 | Place a Resonator, walk more than 32 blocks away, open the pack                    | The message is the "walk closer" one, not the "build one" one                                       |        |
| UG3 | Walk back inside the radius, reopen                                                | The list is there                                                                                   |        |
| UG4 | Slot an **unlinked** upgrade and open the pack                                     | "Not linked — right-click a Network Hub"                                                            |        |
| UG5 | Break the linked hub, open the pack                                                | It says the network cannot be reached rather than showing another network's contents                 |        |
| UG6 | With a Beacon Uplink up, use the strip from another dimension                      | The list is the **linked hub's** network, and withdrawing from it works                              |        |

## UH. Layout, swap, and persistence (4.9, §9.1)

| #   | Test                                                                       | Expected result                                                                                 | Result |
| --- | -------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------- | ------ |
| UH1 | Open the strip on a wide window                                            | More than one column of items                                                                   |        |
| UH2 | Resize the window narrow (or raise the GUI scale), reopen                  | Fewer columns; the panel still fits on screen and the buttons are still under the grid           |        |
| UH3 | Click the **width** button repeatedly                                      | It cycles 1, 2, … 6, then back to `-` (automatic); the strip redraws each time                   |        |
| UH4 | Set it to 3, close the pack, reopen                                        | Still 3                                                                                         |        |
| UH5 | Take the upgrade out, put it in a *different* pack, open that one          | Still 3 — the preference travels with the upgrade                                                |        |
| UH6 | Type a search, then click the **terminal** button                          | The backpack closes and the full terminal opens on the same network, with the search still in it |        |
| UH7 | Press escape from that terminal                                            | Normal close; no leftover strip state, no ghost tab on the next screen you open                  |        |

## UI. Reserves (4.9, §5.3)

| #   | Test                                                                            | Expected result                                                                              | Result |
| --- | ------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------- | ------ |
| UI1 | Set a reserve of 128 iron ingots in the Hub screen, hold 130, click iron in the strip | Nothing moves; actionbar says it is below your reserve and to click again                |        |
| UI2 | Click the same row again straight away                                          | The withdrawal happens                                                                        |        |
| UI3 | Wait ten seconds after the refusal, then click once                             | Refused again — the confirmation expires rather than staying armed                            |        |
| UI4 | Click a *different* item after a refusal                                        | That item withdraws normally; the arming does not carry across rows                            |        |

## UJ. Costing nothing when nobody is looking (4.9, §10)

| #   | Test                                                                                        | Expected result                                                                     | Result |
| --- | ------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------- | ------ |
| UJ1 | Open the Hub screen's Diagnostics tab, note scan cost. Then open a pack with the tab **closed** and watch it | Unchanged — a closed tab asks the server nothing                             |        |
| UJ2 | Open the tab and leave it open on an idle network for a minute                              | Scan cost stays flat; no growing lag                                                 |        |
| UJ3 | With the tab open, have a hopper feed a networked chest                                     | The count updates within a second or two without you touching anything               |        |
| UJ4 | Play with a linked upgrade in your inventory but never open the pack                        | No measurable cost; the upgrade does not tick                                         |        |

## UK. Without Sophisticated installed (4.9)

Run these in the **dev client** (`gradlew runClient`), which has no Sophisticated at all.

| #   | Test                                                | Expected result                                                                              | Result |
| --- | --------------------------------------------------- | ---------------------------------------------------------------------------------------------- | ------ |
| UK1 | Start the dev client                                | Boots normally. No errors about `net.p3pp3rf1y` in the log                                    |        |
| UK2 | Find the upgrade in the creative tab                | It is there, with its texture                                                                 |        |
| UK3 | Hover it                                            | A red line: "Requires Sophisticated Backpacks or Sophisticated Storage"                        |        |
| UK4 | Look for its recipe in JEI                          | **No recipe** — the `mod_loaded` condition kept it out                                        |        |
| UK5 | Right-click a hub with it                           | Nothing happens                                                                               |        |
| UK6 | `gradlew runServer` and let a client connect        | Server boots; no class-loading errors                                                          |        |

---

## Known limits, so they are not reported as bugs

- **The strip has no sort control.** It is always most-held-first. A column three items wide has no room for a
  sort button worth having, and the swap button is one click from the terminal, which has all of them.
- **No withdrawal onto the cursor.** The cursor belongs to the backpack's menu, and a withdrawal landing on it
  would be indistinguishable from a slot click the backpack screen is about to handle itself.
- **No crafting from the strip.** §4.5's grid holds real items and needs somewhere to put them when it closes;
  a strip is a view, not a workbench.
- **The reserve confirmation is an actionbar line, not a dialog** — deliberately, see §9.1.

## Not covered by this plan

- **Cross-dimension use of the *wall* terminal and the Wireless Terminal** has a defect this work found and did
  not fix: `AbstractNetworkMenu` resolves the graph from the *player's* level, so a Wireless Terminal used from
  another dimension looks up a hub position in the wrong level's graph and finds no network. The backpack strip
  resolves the link's own dimension and is correct (UG6 tests it); the terminal is not. It needs its own change
  and its own test row, and it is not in this round.
