# Phase 3 — Manual Test Plan (part 2: the Salvage Bench and uncrafting)

Same shape as every round before it: do the thing, expect exactly that, write what actually happened in
**Result**. Everything here compiles and `SalvageMathTest` passes, but **none of it has been in a running game
yet** — this is the round that finds out.

This covers roadmap items **3.11–3.15**. Items 3.1–3.10 have their own plan in `PHASE3-TEST-PLAN.md`.

**Setup**

1. Creative, and a network with a hub, a link on a chest cluster and a terminal. Keep the Phase 3 network.
2. New in the creative tab: **Salvage Bench**. Nothing else was added.
3. A **restart of the dev client is required** — the block, its menu, its recipe type and its datapack condition
   did not exist in the session you were testing 3.1–3.10 in.
4. Have on hand: an iron pickaxe you have damaged to roughly half, a fresh iron pickaxe, an **enchanted** tool, a
   **renamed** tool (anvil), a **trimmed** piece of armour, a **netherite** tool, a shulker box with something in
   it, an elytra, and a stack of cobblestone.
5. `/vstorage index` still works and is the fastest way to confirm what the network holds before and after.

---

## SA. The block (3.11)

| #   | Test                                                               | Expected result                                                                           | Result |
| --- | ------------------------------------------------------------------ | ----------------------------------------------------------------------------------------- | ------ |
| SA1 | Craft it: iron block + grindstone + Storage Chip + 2 iron ingots   | One Salvage Bench                                                                         |        |
| SA2 | Place it against a trim run                                        | It joins the network — `/vstorage graph` counts it as an access block, like a terminal    |        |
| SA3 | Place one touching no network at all                               | It still places; opening it shows an empty candidates pane rather than an error           |        |
| SA4 | Sneak-scroll it                                                    | Frame material cycles like every other block of ours                                      |        |
| SA5 | Right-click with a dye, then with a plain block                    | Dyes; then wears the block as a facade. Sneak-right-click empty-handed strips it          |        |
| SA6 | Break it                                                           | Drops itself, keeping its wood variant. Nothing else falls out — the bench holds no items |        |
| SA7 | Set `salvageBench.enabled = false`, restart, right-click the bench | Actionbar: "Salvaging is disabled on this server." No screen opens                        |        |
| SA8 | With it still false, look for the recipe in the recipe book / JEI  | **Gone.** The condition removed it, not just greyed it                                    |        |
| SA9 | Set it back to true, restart                                       | Recipe and screen both back                                                               |        |

## SB. The return formula (3.11)

Nothing is consumed in this section — read the middle pane's yield line and the right pane's totals.

| #    | Test                                                                    | Expected result                                                                              | Result |
| ---- | ----------------------------------------------------------------------- | -------------------------------------------------------------------------------------------- | ------ |
| SB1  | Queue a **fresh** iron pickaxe                                          | `100% → 1 iron ingot, 1 stick`. (3 × 1.0 × 0.5 = 1.5 and 2 × 1.0 × 0.5 = 1.0, floored)       |        |
| SB2  | Queue a **half-worn** iron pickaxe                                      | It is **refused**: "Too worn to return anything" (0.75 floors to nothing)                    |        |
| SB3  | Queue a fresh diamond pickaxe                                           | `100% → 1 diamond, 1 stick`. Same arithmetic; the material is the only difference            |        |
| SB4  | Queue a fresh iron chestplate (8 ingots)                                | `100% → 4 iron ingots`                                                                       |        |
| SB5  | Queue a **netherite** pickaxe, fresh                                    | 1 netherite ingot **and** the diamond-tier materials, with the ingot line a different colour |        |
| SB6  | Queue the same netherite pickaxe nearly broken                          | The netherite ingot is **still 1** — tier materials are never scaled                         |        |
| SB7  | Queue a **trimmed** helmet                                              | The trim material comes back at 1, in the "whole" colour; no smithing template               |        |
| SB8  | Set `returnTemplates = true`, restart, queue it again                   | The smithing template appears as a second whole line                                         |        |
| SB9  | Set `efficiency = 0.99` and `rounding = ceil`, restart, queue a pickaxe | 2 ingots, never 3. Crafting then salvaging is still a loss                                   |        |
| SB10 | Set `efficiency = 2.0`, restart                                         | Behaves identically to 0.99 — the config is clamped in code                                  |        |
| SB11 | Queue a stack of cobblestone                                            | It is not even listed as a candidate: the Salvage tab lists damageable items                 |        |

## SC. The refusals (3.11)

| #   | Test                                        | Expected result                                                    | Result |
| --- | ------------------------------------------- | ------------------------------------------------------------------ | ------ |
| SC1 | Queue an enchanted tool                     | "Enchanted — use a grindstone first". Never stripped               |        |
| SC2 | Queue a renamed tool                        | "Named — the name would be lost"                                   |        |
| SC3 | Queue an elytra                             | "Cannot be salvaged" (`vstorage:unsalvageable`)                    |        |
| SC4 | Look for a totem of undying in the pane     | Not listed at all — it has no durability, so it is not a candidate |        |
| SC5 | Queue a shulker box with something in it    | "Holds items — click to empty it into the network"                 |        |
| SC6 | Click that row                              | The box is emptied into the network and comes back empty           |        |
| SC7 | Queue a **trident** (damageable, no recipe) | "No recipe — nothing to give back"                                 |        |
| SC8 | Queue several enchanted tools at once       | The right pane says "N skipped: Enchanted…" as **one** line        |        |
| SC9 | Press Salvage with only refused rows        | Nothing is consumed. Check `/vstorage index` before and after      |        |

## SC2. Curses (added after round 3)

A grindstone strips every enchantment **except** curses, so "use a grindstone first" was impossible advice for a
cursed item and the bench refused it for ever. An item whose only enchantments are curses is now treated as
unenchanted. Nothing else about the enchantment rule changed.

| #    | Test                                                                    | Expected result                                                         | Result |
| ---- | ----------------------------------------------------------------------- | ----------------------------------------------------------------------- | ------ |
| SC10 | Queue a tool with **only Curse of Vanishing** on it                      | Accepted, and it salvages like a plain tool of that wear                 |        |
| SC11 | Queue armour with **only Curse of Binding**                               | Accepted                                                                 |        |
| SC12 | Queue a tool with **Curse of Vanishing and Efficiency**                   | Still refused: "Enchanted — use a grindstone first"                      |        |
| SC13 | Grindstone that tool, then queue it again                                 | Now accepted — the curse alone does not refuse it                        |        |
| SC14 | Uncraft a **cursed netherite** tool on the Uncraft tab                    | Accepted, ingot back whole                                              |        |
| SC15 | Turn automation on, filter the item, put a **cursed worn** tool in         | Scrapped — automation follows the same rule                              |        |
| SC16 | Put a **cursed and enchanted** worn tool in with automation running        | Never touched                                                            |        |

## SD. The three panes (3.12)

| #    | Test                                                   | Expected result                                                           | Result |
| ---- | ------------------------------------------------------ | ------------------------------------------------------------------------- | ------ |
| SD1  | Put ten damaged tools of different wear in the network | All ten are listed, **worst durability first**                            |        |
| SD2  | Look at the durability bars                            | They match the tools, green through amber to red                          |        |
| SD3  | Hold a damaged tool in your own inventory              | It is listed too, marked "on you" rather than "in network"                |        |
| SD4  | Left-click a candidate                                 | One is queued. The middle pane grows a row with its exact yield           |        |
| SD5  | Right-click a candidate                                | Up to 64 are queued, bounded by how many exist                            |        |
| SD6  | Left-click a queued row                                | One is removed; the row disappears when it empties                        |        |
| SD7  | Press the `x` button                                   | The whole queue clears                                                    |        |
| SD8  | Scroll each pane with more than five rows in it        | The left and middle panes scroll independently                            |        |
| SD9  | Press **Salvage** once                                 | The label becomes "Click again to confirm". **Nothing has been consumed** |        |
| SD10 | Add a row, then look at the button                     | It is back to "Salvage" — an edit takes the confirmation away             |        |
| SD11 | Press it twice                                         | The queue runs, the items are gone, the yields are in the network         |        |
| SD12 | Do the same with the network's chests **full**         | Yields go to your inventory instead; nothing is destroyed                 |        |
| SD13 | Break the hub, reopen the bench, queue and salvage     | Yields go to your inventory, and the right pane warned you they would     |        |
| SD14 | Look for a "salvage everything" button                 | There is none, anywhere                                                   |        |
| SD15 | Close the screen with a queue in it, reopen            | The queue is empty, and nothing was consumed                              |        |

## SE. Uncrafting by tier (3.14)

| #   | Test                                                                                                    | Expected result                                                               | Result |
| --- | ------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------- | ------ |
| SE1 | Switch to the **Uncraft** tab                                                                           | The queue empties. Candidates are now only items with a chain                 |        |
| SE2 | A netherite pickaxe is in the network                                                                   | It is listed                                                                  |        |
| SE3 | An iron pickaxe is in the network                                                                       | It is **not** listed — no chain names it                                      |        |
| SE4 | Queue the netherite pickaxe                                                                             | Row reads a diamond pickaxe **and** 1 netherite ingot                         |        |
| SE5 | Run it                                                                                                  | A diamond pickaxe and a netherite ingot arrive; the netherite pickaxe is gone |        |
| SE6 | Queue the resulting diamond pickaxe on the Uncraft tab                                                  | "Nothing to step down to" — one click, one tier, and diamond is the floor     |        |
| SE7 | Uncraft a nearly-broken netherite pickaxe                                                               | The ingot still comes back whole; the diamond pickaxe keeps its damage        |        |
| SE8 | Delete `data/vstorage/recipe/uncraft/` from the built jar or override it in a world datapack, `/reload` | The Uncraft tab lists nothing at all                                          |        |
| SE9 | Switch back to Salvage and then to Uncraft                                                              | The queue is emptied both times                                               |        |

## SF. Automation (3.15)

| #    | Test                                                             | Expected result                                                                  | Result |
| ---- | ---------------------------------------------------------------- | -------------------------------------------------------------------------------- | ------ |
| SF1  | Open the **Auto** tab with the default config                    | "Idle. Needs the switch on, a filter, and the server to allow it."               |        |
| SF2  | Turn the switch on, leave the filter empty                       | Still idle, and the filter column says "No filter · nothing will be scrapped"    |        |
| SF3  | Click an iron pickaxe in your inventory                          | It is listed in the filter                                                       |        |
| SF4  | Look at the status line, with `automation = false` in the config | Still idle — the server's switch wins                                            |        |
| SF5  | Set `salvageBench.automation = true`, restart, reopen            | "Running: worn items matching the filter are scrapped."                          |        |
| SF6  | Put a **fresh** iron pickaxe in the network and wait             | Nothing happens. Automation never touches an undamaged item                      |        |
| SF7  | Put a pickaxe at 50% durability in                               | Nothing happens — above the 10% threshold                                        |        |
| SF8  | Put one at 5% in                                                 | It is scrapped, and the ingots arrive in the network                             |        |
| SF9  | Press + until the threshold reads 100%, then put a 50% one in    | Now it is scrapped                                                               |        |
| SF10 | Put an **enchanted** worn pickaxe in                             | Never touched, whatever the filter says                                          |        |
| SF11 | Put a **renamed** worn pickaxe in                                | Never touched                                                                    |        |
| SF12 | Put a **trimmed** worn helmet in and list helmets                | Never touched — automation refuses trims even though manual salvage returns them |        |
| SF13 | Set an item reserve on iron pickaxes in the Hub                  | Automation stops at the reserve; it never breaks one                             |        |
| SF14 | Cycle the redstone mode to "While powered", no signal            | Nothing is scrapped until it is powered                                          |        |
| SF15 | Set "One per pulse" and pulse a button                           | Exactly one item per rising edge                                                 |        |
| SF16 | Turn the switch off and watch `/vstorage index` cost             | The bench leaves the tick set entirely — it is not a node that returns false     |        |
| SF17 | Break the bench while automation is running                      | It stops, and nothing is left behind in the node set                             |        |

## SG. The invariant, in a game (3.13)

The unit test proves this exhaustively without a world; these two rows are the sanity check that the game agrees.

| #   | Test                                                          | Expected result                                        | Result |
| --- | ------------------------------------------------------------- | ------------------------------------------------------ | ------ |
| SG1 | Craft an iron pickaxe from the network, then salvage it fresh | You are down at least one ingot. Never level, never up |        |
| SG2 | Do the same with `efficiency = 0.99` and `rounding = ceil`    | Still down. Still never level                          |        |

---

## Notes for whoever runs this

- **`/vstorage index` before and after every consuming row.** The whole feature is about items disappearing on
  purpose, so "did anything else disappear" is the question this plan cannot answer by looking at a screen.
- **The bench holds nothing.** If breaking one ever drops an item, that is a bug and not a feature — the queue
  lives on the open menu by design (§4.14).
- **Config changes need a restart**, not a `/reload`: `salvageBench.*` is a server config, and the recipe
  condition in SA8 is only re-evaluated when datapacks are read.
