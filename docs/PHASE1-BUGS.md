# Phase 1 test round 1 — findings

From `docs/PHASE1-TEST-PLAN.md`, filled in 2026-08-19. 110 rows run. Ordered by what breaks the mod worst,
with the cause where it is known rather than guessed.

Legend: **[fixed]** done, in the build · **[watch]** re-test in game — the cause is believed to be one of the
fixes above · **[scope]** not a bug, a phase.

**Round 2 is ready to test.** Everything marked [fixed] is in the current build, `gradlew build` and the unit
tests are green, and two regression tests cover the cluster bug (#2) so it cannot come back silently.

---

## Confirmed causes

| #   | From                | Symptom                                                                                                                                         | Cause                                                                                                                                                                                                                                                                        | State   |
| --- | ------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------- |
| 1   | G1, F11, F12, notes | Every Hub tab draws nothing — tab buttons and the bulk button are there, the content area is blank                                              | `enableScissor` transforms its rectangle **by the current pose**, and `extractLabels` runs with the pose already translated to the panel's corner. Passing screen coordinates translated them a second time, putting the clip rectangle off to the right of everything drawn | [fixed] |
| 2   | B3, notes ×2        | Break a container next to a link and the cluster empties; put it back and it stays empty. A link placed _before_ its containers never sees them | `ClusterCache.invalidateAt` only dirtied a cluster when the changed block touched a **current member**. A cluster with no members left touches nothing, so nothing could ever bring it back                                                                                  | [fixed] |
| 3   | D1, J1              | A double chest counts every item twice, and its slot total twice                                                                                | Vanilla exposes the **combined** handler on _both_ halves, so a cluster holding both halves reads the same 54 slots twice                                                                                                                                                    | [fixed] |
| 4   | A3, A6, L2          | Trim, link and hub take forever to mine and drop nothing; only the terminal drops                                                               | All three are `requiresCorrectToolForDrops()` and were in no `minecraft:mineable/*` tag, so no tool is ever the correct one. Explosions ignore the tool check, which is why blowing them up dropped them                                                                     | [fixed] |
| 5   | C2, C4, J4, notes   | "No hub on this network" on a network that has one; no chat warning when the second hub goes down; the cluster cap never warns                  | Placement hooks read the graph **in the same tick the placement was queued**, before the once-per-tick flush that actually merges it (§10's coalescing). They were reading the state from before their own block existed                                                     | [fixed] |
| 6   | J6                  | Raising `scanInterval` changes nothing                                                                                                          | The budget bounded _throughput_ but nothing bounded a single cluster's **rate**: with few clusters the cursor came round every few ticks regardless of the interval                                                                                                          | [fixed] |
| 7   | C1, C5              | Terminal refuses to open with no hub / two hubs, actionbar only                                                                                 | Deliberate at the time, and wrong: §7 specifies empty states that say what to do, and the strings for them already exist. The screen should open and explain itself                                                                                                          | [fixed] |
| 8   | D4, I6              | Terminal flashes "Nothing stored yet" for a frame before the items appear                                                                       | The empty state drew before the first sync arrived, so "no rows yet" and "network is empty" looked the same                                                                                                                                                                  | [fixed] |
| 9   | E11                 | Search box has focus and cannot be left, so `Space` types a space                                                                               | Auto-focus with no way to drop focus                                                                                                                                                                                                                                         | [fixed] |
| 10  | B11                 | An excluded container that is broken keeps its exclusion, so a new container in that spot is excluded too                                       | Exclusions are keyed by position and nothing cleared them when the block went                                                                                                                                                                                                | [fixed] |
| 11  | F1                  | A deposit lands in some chest of the cluster rather than the chest already holding that item                                                    | §5.1's top-up pass picks the _cluster_; inside a cluster the containers were tried in scan order. The same two-pass rule has to run inside the cluster too                                                                                                                   | [fixed] |

## What changed, in one line each

- **#1** — the Hub screen's clip rectangle is now panel-local. Every tab draws.
- **#2** — a cluster is dirtied by anything touching **its link** as well as its members, so an emptied cluster
  can be refilled and a link can be placed before its containers. Two regression tests.
- **#3** — one half of a double chest is skipped (`ChestType.LEFT`), so its inventory is read once.
- **#4** — trim, link and hub joined `mineable/pickaxe`, the terminal `mineable/axe`. No `needs_*_tool` tag:
  the tier gate paces ore, and these are crafted from what you already had.
- **#5** — placement hints are queued and answered **after** the per-tick flush (`PlacementNotices`), which is
  the only moment the graph includes the block that was just placed.
- **#6** — the scanner keeps a per-cluster due tick, so `scanInterval` bounds how often _one_ cluster is read;
  the budget still bounds how many are read per tick.
- **#7** — terminal and hub both open on a broken network and say what is wrong, on the screen, where the
  player is already looking.
- **#8** — "Reading the network…" until the first packet lands, because "no rows yet" is not "network empty".
- **#9** — clicking outside the search box, or pressing escape once, drops its focus.
- **#10** — an exclusion is retired when the container it was on is broken.
- **#11** — inside a cluster, containers already holding the item are filled first, matching what §5.1 does
  between clusters.

## To re-test once the above land

| #   | From | Symptom                                                               | Why it is parked                                                                                                                                                               | State   |
| --- | ---- | --------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ | ------- |
| 12  | F3   | Insert target switches when the terminal is reopened                  | Both candidate ranking inputs — free slots and merge space — were being read double for double chests (#3), which is enough on its own to flip a tiebreak between two clusters | [watch] |
| 13  | F7   | Extraction takes the nearest cluster rather than partial stacks first | Same reason: the partial-stack figure comes from the same doubled snapshot. The planner's own ordering is asserted in unit tests and is correct there                          | [watch] |
| 14  | I4   | Trims dropped when blown up but not when mined                        | Explains itself once #4 lands                                                                                                                                                  | [watch] |

## Round 2 — UI, found on the re-test

| # | Symptom | Cause | State |
|---|---------|-------|-------|
| 18 | The Map opens zoomed so far out the whole base is a dot in the middle | The zoom defaulted to one pixel per block and nothing ever fitted it to the network. It now measures the network's extent on the first sync and fits it, capped at eight pixels per block so a two-cluster network does not fill the panel with two huge squares. Fitted **once**, not on every sync — a map that re-zoomed whenever a chest changed would be unusable | [fixed] |
| 19 | No way to edit extract priority in the Priority tab | The ladder only ever wrote `insertPriority`, which can express half of what §5.2 allows. A switch on the button strip now picks what dragging rewrites — Insert, Extract, or Both — and every row shows both numbers with the edited one bright, so "fills first, empties last" is visible rather than hidden | [fixed] |
| 20 | The Groups tab's buttons sit on top of the player inventory | The button strip was positioned at the bottom edge of the content area, which is where the inventory starts. It was invisible while one button hid in the corner and obvious the moment four spanned the panel. The content area is two rows shorter now and the strip has its own row | [fixed] |

## Not bugs

| #   | From     | Note                                                                                                                                                                       |
| --- | -------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 15  | E10      | "No filter screen" — filter _editing_ has no UI yet. The filter model, and routing's use of it, are in; the editor is a Phase 2 item and is now written down as one (2.14) |
| 16  | D16, E11 | Resizable layout (2.4) and quick deposit (2.8) are Phase 2 by design; the rows were there to confirm they are absent rather than broken                                    |
| 17  | L5       | Two players on one network needs a second client; untested rather than failing                                                                                             |
