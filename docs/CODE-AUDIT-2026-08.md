# Code audit — whole codebase against `OVERVIEW.md`

**Date:** 2026-08-22 · **Branch:** `feat/backpack-terminal-upgrade` (`be400fb`) · **Scope:** all 210 files /
33,371 lines of `src/main/java`, plus `src/test`, `src/generated`, `build.gradle` and the language file.

**Method.** Every block and item in `VSBlocks`/`VSItems` was read against the section of `OVERVIEW.md` its own
javadoc cites, then the shared machinery underneath them (routing, index, graph, settings, salvage, crafting,
station, wireless, chunk keeping) was read against §5, §10 and §3.3. `./gradlew compileJava test` passes
(exit 0). Mechanical sweeps for unused imports, unreachable private methods and unreachable public API were run
across every file rather than sampled.

**Verdict.** The code does what the spec says, and the parts that decide whether the mod is good — §5.1's two
passes, §5.6's reject-never-void, §10's event-driven graph and staggered scan, §4.14's loss invariant — are
implemented as described and in most cases better argued in the code than in the spec. The gaps are almost all
of one shape: **a feature is implemented, persisted and honoured at runtime, but has no way to be reached from
inside the game.** Four per-cluster settings and one hard salvage rule are in that state. Nothing found
destroys a player's items in normal play.

---

## 1. Real defects

### 1.1 Four documented per-cluster settings have no UI — §5.2, §5.4

`ClusterSettings` (`settings/ClusterSettings.java:27`) carries all nine fields §5.4 lists. The record
serialises them, `NetworkRouter` honours all of them, and `ClusterSettingsPayload` transports them. But the Hub
screen only ever writes four: insert priority, extract priority, mode and filter (plus group). The tell is that
these copy-with methods are never called from anywhere:

| Method                                         | Setting                                                        | Spec |
| ---------------------------------------------- | -------------------------------------------------------------- | ---- |
| `ClusterSettings.withSticky` (`:188`)          | Sticky — "accept only items already present", the arrows chest | §5.4 |
| `ClusterSettings.withCapacityGuard` (`:175`)   | Capacity guard — leave N slots free for hoppers and players    | §5.4 |
| `ClusterSettings.withVoidOverflow` (`:214`)    | Void overflow — the cobble sink                                | §5.4 |
| `ClusterSettings.withExtractStrategy` (`:227`) | `CONSOLIDATE` / `DRAIN_FULL` / `NEAREST`                       | §5.2 |

Consequences, in order of how much they matter:

- **`ExtractStrategy.DRAIN_FULL` and `NEAREST` are unreachable.** Every cluster sits at `CONSOLIDATE` for the
  life of the world, because that is `ClusterSettings.DEFAULT` and nothing can change it. §5.2 presents the
  three as a per-cluster choice.
- **Void overflow cannot be switched on.** §5.4 calls for it "explicit, off by default, double confirmation",
  and §6 names it among the destructive actions that confirm first. The confirmation dialogue does not exist
  because the toggle does not exist. The mod is therefore _safer_ than the spec, and the one item-destroying
  branch in `NetworkRouter.insert` is unreachable — but the feature is missing, not delivered.
- **Sticky and capacity guard are missing features**, both named in §5.4 and both cited by name in the routing
  code that implements them (`NetworkRouter.java:118–124`).

The fix is UI, not logic: a per-row detail panel or an inspector section on tab 2. Everything under it is
already written and already correct.

### 1.2 §4.15's one hard rule is not enforced for upgrades

§4.15: _"Contents and upgrades are never destroyed. A non-empty backpack is refused … installed upgrades must be
removed first."_ `SalvageRefusal.HAS_UPGRADES` exists (`salvage/SalvageRefusal.java:47`) and has a language
string (`en_us.json:350`, "Remove its upgrades first") — **and is never returned by any code path.** A grep
across `src/` finds the declaration and nothing else.

`SalvageResolver.sharedRefusal` refuses only on contents, via `DataComponents.CONTAINER` and
`BUNDLE_CONTENTS` (`salvage/SalvageResolver.java:115`). Sophisticated backpacks keep installed upgrades in their
own component, not in `minecraft:container`, so an Uncraft of a backpack that still has upgrades in it is not
refused by anything. The contents half of the rule is enforced; the upgrade half is not.

Two honest caveats: I did not confirm from Sophisticated's source which component holds installed upgrades, and
the enum constant plus the language line suggest the check was intended and lost rather than never written. What
is certain is that **no component other than contents is examined**, so no upgrade of any kind on any item
blocks a salvage or an uncraft.

### 1.3 There are no gametests

`build.gradle:61–72` wires `runGameTestServer` to `neoforge.enabledGameTestNamespaces = vstorage`, and
`CLAUDE.md` says _"There is exactly one of these so far, which is worth knowing before treating a green run as
coverage."_ There are **zero**: no `@GameTest`, no `@TestHolder`, no gametest class anywhere in `src/`. A green
`runGameTestServer` currently means the server started.

Related, and worth stating together: §10 names four CI-benchmarked targets. One of them has a harness —
`ComponentIndexBenchmarkTest` covers the 50 µs single-block graph update on a 512-cluster network, and does it
properly (structural assertions always run; timings assert only under `-PvstoragePerf`). The other three —
0.5 ms/tick at 512 clusters / 50k items / 8 open terminals, terminal open-to-interactive under 100 ms, zero
allocation churn in the scan loop — have no test of any kind.

The 19 JUnit classes that do exist (2,872 lines) are well chosen and cover exactly the game-free algorithm
classes CLAUDE.md says they should.

### 1.4 A void sink can void items it refuses to accept

`routing/NetworkRouter.java:116–124`:

```java
if (settings.voidOverflow()) {
    voidSinks.add(linkPos);          // ← recorded here
}

ClusterSnapshot snapshot = data.index().snapshotOf(linkPos);
boolean holdsItem = snapshot.countOf(resource) > 0;
if (settings.sticky() && !holdsItem) {
    continue;                        // ← but the cluster is rejected here
}
```

A cluster that is both sticky and a void sink, and does not already hold the item, is added to `voidSinks` and
_then_ dropped from the candidate list. It never receives the item and it destroys the leftover anyway. The
comment above the check explains carefully why `voidOverflow` is tested after mode and filter — the same
argument applies to sticky and the check is on the wrong side of it. Move it below the `continue`.

Unreachable today because of 1.1, which is why it is last in this section rather than first.

---

## 2. Spec drift — code is right, `OVERVIEW.md` is out of date

CLAUDE.md's rule is that the overview wins and a disagreement means the overview is stale. These four are
disagreements where the code made the better call.

1. **§4.8 Storage Monitor** — spec: _"Left-click withdraws a stack."_ Code: one item per click, a stack while
   sneaking (`StorageMonitorBlockEntity.withdrawAmount`, `:130`). The change is a recorded decision —
   `PHASE3-BUGS.md` §5, "Left-clicking a monitor took a whole stack — `[fixed]`" — but §4.8 was never updated.
2. **§12 Tool Link recipe** — spec: _"iron block + amethyst block + Storage Chip + the station's own material."_
   Code: one shapeless recipe, iron block + amethyst block + chip (`VSRecipes.java:202`). This is correct:
   §4.10 makes the supported station list open-ended by rule, so "the station's own material" cannot be
   expressed as recipes for stations that do not exist yet. The spec line is unimplementable and should be
   rewritten, not the recipe.
3. **§11 Storage Manual** — spec: _"given on first Storage Chip craft."_ Code: a shapeless recipe
   (`VSRecipes.java:127`). Craftable, never granted.
4. **§4.12 Config Card** — spec: _"**Named** filter template."_ The card carries a `NodeSettings` with no name
   field. (It also carries more than a filter — see §4.7 below.)

---

## 3. Spec details not implemented, in tasks marked `[x]`

These are small, all cosmetic or ergonomic, and all inside a TASKLIST line that reads as done.

1. **Two of six terminal sorts are missing.** §7 lists _Name / Count / Mod / Recently added / Durability /
   Cluster order_. `TerminalView.Sort` (`client/screen/TerminalView.java:44`) has `NAME`, `COUNT`, `MOD`,
   `DURABILITY`. No "recently added", no "cluster order". TASKLIST 1.27 and 2.6 are `[x]`. The search vocabulary
   beside it is complete — `@`, `#`, `$`, `*`, `>`/`<`, `%`, `damaged`, `!` negation, all ANDed — and matches
   both §7 and §4.13.
2. **No "?" button on any screen.** §11: _"every screen has a '?' that opens the relevant page."_ `ManualScreen`
   is constructed from exactly one place, `VSClientInput:41`, the item's own right-click. §11's _"every book
   entry links to the recipe"_ is also absent. TASKLIST 2.13 is `[x]`. (The manual itself is generous — 14
   chapters against §11's 11.)
3. **The Armory Rack model does not show its contents.** §4.13: _"the model displays the last few items placed
   (a sword, a bow, a helmet on pegs), so a wall of racks reads as an armoury rather than as a wall of
   identical blocks."_ Only one block entity renderer is registered in the whole mod
   (`VanillaStorageClient:80`, the Storage Monitor); the rack is a static orientable model
   (`VSModels.java:55`). TASKLIST 2.7 is `[x]`.
4. **The spec contradicts itself about the rack's back face.** §4.13 gives the rack a "camouflageable back
   face"; §8's facadeable list — trims, Storage Links, Tool Links, the three nodes, terminal back faces,
   monitor frames — omits it. `ArmoryRackBlock` extends `Block`, not `NetworkNodeBlock`, so it follows §8 and
   cannot be facaded. One of the two sections needs correcting; §8 reads like the deliberate one.

---

## 4. Already-tracked gaps, with their concrete consequence

Not defects — TASKLIST has them as `[ ]`. Recorded because the _effect_ of one of them is bigger than its task
line suggests.

**§9.2 Sophisticated Storage specifics (TASKLIST 4.10).** `vstorage:priority/drawer_like` and
`vstorage:priority/bulk` both generate as `{"values": []}`
(`src/generated/server/data/vstorage/tags/block/priority/`). Nothing in the mod, and nothing Sophisticated
ships, puts a limited barrel in the drawer tag. So with Sophisticated Storage installed:

- §5.5's headline row, _limited barrel → **+20 / +20**, "drawer-first out of the box"_, does not happen. A
  limited barrel sits at 0/0 like a vanilla chest.
- §5.5's _upgraded barrel / chest → +10 / +10_ does not happen either.
- §9.2's _"They carry the drawer priority tag"_ is not true.

Worth separating out what **does** work: because routing goes through the container's item capability, limited
barrels' per-slot limits, upgrade-modified capacity and their void/compacting upgrades are honoured by
construction, exactly as §9.2 asks — that half needs no code. What is missing is two optional tag entries and
the two remaining §9.2 bullets (warn when a Sophisticated controller already claims a container; read their
display and lock state).

**§9.3 Jade/WTHIT + Curios (TASKLIST 4.11).** §4.2 promises the Storage Link _"shows the cluster's item count on
hover (Jade/WTHIT)"_. No Jade integration exists, so that line of §4.2 is unfulfilled by a Phase 4 task, not by
an oversight.

---

## 5. Dead code and hygiene

Nothing here changes behaviour; all of it is noise a future round would have to read past.

| Location                                                  | What                                                                                                                                                                                                                                                           |
| --------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `block/NetworkHubBlock.java:79`                           | `warnConflict` — unused private method, superseded by `PlacementNotices`. The only genuinely unreachable private method in the mod.                                                                                                                            |
| `block/StorageLinkBlock.java:55`                          | `hint` — unused package-private method.                                                                                                                                                                                                                        |
| `automation/NodeRole.java`                                | `acceptsPatternEntries` — unused. The rule it describes is enforced directly in `AutomationNodeBlockEntity.runStock`, which reads `filter().items()`.                                                                                                          |
| `routing/NetworkRouter.java:412`                          | `execute(…, boolean inserting)` — only ever called with `false` (`:251`). The `insertIntoCluster` branch is dead; `executeInsert` is the live insert path. Drop the parameter.                                                                                 |
| `compat/sophisticated/SophisticatedHooks.onStorageOpened` | The debug probe from this branch's last five commits. Log-once diagnostic; remove before merge.                                                                                                                                                                |
| Unused imports                                            | `NetworkHubBlock` (`NetworkStatus`), `StorageLinkBlock` (`ChatFormatting`, `VSConfig`, `NetworkStatus`), `StorageTerminalBlock` (`NetworkStatus`), `TerminalMenu` (`LongList`, `LongSet`, `EquipmentSlot`, `ClusterAccess`), `WirelessLink` (`ByteBufCodecs`). |
| `client/screen/TerminalView.java`                         | `java.util.Map` imported twice.                                                                                                                                                                                                                                |

### One performance note

`routing/NetworkRouter.java:238` calls `topPriority(candidates)` inside the candidate loop, which walks the
list already built. That is O(n²) in cluster count for every extract. At §10's stated target of 512 clusters
it is ~131k comparisons per withdrawal, inside the 0.5 ms/tick budget that has no benchmark (1.3). Track the
running maximum in a local instead — the surrounding logic does not change.

---

## 6. Functionality beyond the spec

All of this is welcome; it is listed because you asked to be told. Nothing here contradicts a spec rule.

**Safety and correctness additions**

1. **A hard loss cap on salvage.** `SalvageMath.materialReturn` clamps every result at `ceil(consumed) - 1`.
   §4.14's formula does not mention it, and it is the reason `rounding = ceil` with a high efficiency cannot
   turn one ingot into one ingot forever. §4.14 promises the loss invariant; this is the line that holds it for
   configurations the formula alone would not.
2. **`NO_YIELD` refusal.** An otherwise-fine item whose yield rounds to zero is refused rather than consumed
   for nothing (`SalvageResolver.resolve`). Not in §4.14, and squarely in its spirit.
3. **Multi-tier salvage walk.** §4.14 describes one tier step (netherite → the diamond item beneath it). The
   code walks up to eight, so a modded five-tier tool returns each upgrade material it was actually paid for.
4. **Insert re-planning.** `NetworkRouter.MAX_INSERT_ROUNDS` re-plans up to three times around clusters that
   accepted _nothing_. §5.6 says plans are caps rather than promises but describes carrying a shortfall forward,
   not re-planning. The comment records the case that motivated it (a rack outranking chests and then declining
   cobblestone), which is a real bug this prevents.
5. **Per-block ordering inside a winning cluster.** `ContainerDefaults.blockPriority` plus
   `NetworkRouter.insertIntoCluster` apply the §5.1 top-up idea one level down: within the chosen cluster,
   containers that already hold the item go first, and better-ranked blocks before worse. §5.1 and §5.5 are
   per-cluster throughout. Documented in-code as "S6, decided", and it is what makes a rack in a chest wall
   actually get the sword.
6. **Automatic read-only for furnace-only clusters.** `ContainerDefaults.forCluster` returns
   `ClusterMode.READ_ONLY` for a cluster whose every member is a furnace-like, so the Hub screen shows an honest
   mode rather than a cluster that silently does nothing. §5.5 says furnace-likes are never auto-touched; it
   does not say the cluster's mode changes.
7. **Facade donors with block entities are refused.** Not in §8; added after a Phase 1 round where holding a
   chest and right-clicking a trim ate the chest.
8. **Painting a block that has a screen requires the Tuner in hand.** `NetworkNodeBlock.cosmeticsUnlocked`,
   overridden by the Hub, the terminals, the Artisan and Salvage benches, the nodes, the uplink and the Tool
   Link. §8 says "hold any block, right-click, done" with no qualification. Deviation-as-improvement from a
   Phase 3 report, and worth folding into §8 rather than leaving as drift.

   **Resolved in round 4, and the other way round.** The gate is gone, and so is the bare-handed gesture it was
   qualifying: §8.3 makes the Paint Brush the only way to change any appearance, so there is one rule instead of
   two tiers. `cosmeticsUnlocked` and `holdingTuner` no longer exist.

**Capability additions**

9. **Debug commands beyond §3.3's `graph`:** `/vstorage insert`, `extract`, `cluster`, `index`.
10. **`<count`, `>N%` and `<N%` search terms.** §7 documents `>count` only.
11. **A bounded LRU tooltip cache** (2048 entries) behind the `$tooltip` search, so the promise that typing
    stays instant survives a large network.
12. **The Config Card carries a whole `NodeSettings`** — redstone mode, round-robin and stock amount as well as
    the filter — so a card written at one node reproduces the node, not just its list. §4.12 says "filter
    template".
13. **`automation.nodeResolveInterval` plus per-node caching** of the item list resolved from a `#tag`, `@mod`
    or blacklist export filter. §4.7 does not mention it; it is what keeps a pattern filter from costing a
    network-wide read every eight ticks.
14. **`WirelessSession`** — a terminal opened from a backpack strip survives the resize drag, which would
    otherwise close it because there is nothing in hand to re-read. §9.1 does not raise the case.
15. **The Tool Link reports its feed status** as a second line on right-click, and `StationXp` says "XP bank
    full — claim it first" rather than failing quietly. §4.10 asks for the second; the first is extra.
16. **The Storage Manual has 14 chapters** against §11's 11.
17. **The Tuner refuses non-containers** with its own message rather than accumulating exclusions on blocks that
    were never candidates. §3.1 does not specify a failure mode.

---

## 7. Verified correct — spot-checked and matching the spec

Recorded so a later round knows what was already read rather than re-reading it.

- **§5.1 insert / §5.2 extract.** `InsertPlanner` and `ExtractPlanner` are the spec's pseudocode, including both
  passes, the fewest-free-slots tiebreak with its `spreadInserts` inversion, the three extract strategies, and a
  stable cluster-key final sort in every comparator (§5.6).
- **§5.6 reject, never void.** Every one of the 21 call sites that consumes a `NetworkRouter.Result` reads
  `moved() + voided()`, so nothing is double-counted and nothing is silently dropped. Every path that could
  lose an item ends at `Containers.dropItemStack` with a comment saying why the alternatives were worse.
- **§5.3 reserves.** One arithmetic path (`NetworkSettings.allowedByReserve`) with `respectReserve` as the only
  difference between automation and a confirmed player action. `DockStock` and `StationFeeder` pass `true`.
- **§4.7 nodes.** Batch 8, interval 8, the three redstone modes with pulse consumption, round-robin via
  `NodeMath`, and the empty-filter asymmetry between Import and Export/Stock exactly as §4.7 argues it.
  `NodeMath.intervalElapsed` still carries the `Long.MIN_VALUE` overflow note that was Phase 3's whole
  automation failure.
- **§4.10 Tool Link.** Open-ended by `getMenuProvider`, 1:1 both ways via deterministic tie-breaks in the
  game-free `StationRules`, the 64-block attribute ceiling documented as the implementation limit §4.10 admits
  to, an XP bank that refuses rather than voids at 1,395, and both removal hooks paying the bank out.
- **§4.9 Backpack Dock.** All four gestures, one item enforced with the `ItemAccessResourceHandler` multiply
  trap explained, empty dock still in `cluster_members`, pack dropped beside a broken dock.
- **§4.13 Armory Rack.** 54 slots, the inherent filter in one method that every entry path goes through, a
  custom menu because a vanilla `Slot` never asks the container, and `saveAdditional`/`loadAdditional` present —
  the bug that emptied a rack on chunk unload is fixed and the reason is written down.
- **§4.14 salvage.** Formula, clamped efficiency at 0.99, floor default, tier and trim materials at 100%,
  templates behind config, the curse exception driven by `#minecraft:curse`, and automation's extra refusals
  behind a single `automated` boolean rather than a second implementation.
- **§4.6 planner.** Stock satisfies ingredients but never the root — "craft means craft" — with claim rollback
  on a failed option, a cycle guard, `MAX_NODES` truncation, and `UpgradeSet.stepTicks` giving exactly
  §4.6's 20 → 4 ticks at three Speed Upgrades.
- **§3.3 chunk keeping.** Tickets rather than a per-tick pass, non-spawning, capped at 512 with a sorted stable
  selection and a warning logged once, beacons and stations added after the cap for the reasons §3.3 gives.
- **§10 index.** Round-robin cursor, per-cluster due times, adaptive back-off, a bounded skip budget, synchronous
  refresh after our own moves, measured cost reported to the Diagnostics tab.
- **§12 recipes.** All 17 blocks and all 11 items have recipes, wood variants generated across all 15 families
  (§8's list, exactly).
- **Persistence.** Every block entity that holds items or settings — rack, dock, monitor, node, artisan bench,
  crafting terminal — overrides both `saveAdditional` and `loadAdditional`.

---

## 8. Suggested order of work

1. §1.2 — the salvage upgrade refusal. It is the only finding where a player can lose something they made.
2. §1.4 — the four-line reordering in `NetworkRouter.insert`, done at the same time as §1.1 so it is tested
   once the settings become reachable.
3. §1.1 — UI for sticky, capacity guard, void overflow (with §5.4's double confirmation) and extract strategy.
   The largest piece of work here and entirely front-end.
4. §4 — two optional tag entries for Sophisticated's limited barrels and upgraded barrels/chests. Small, and it
   restores §5.5's headline behaviour.
5. §1.3 — at least one real gametest, and a correction to CLAUDE.md's claim in the meantime.
6. §5 — the dead-code sweep and the O(n²) in `extract`.
7. §2 and §3 — the spec corrections and the three unimplemented cosmetic details.
