# Vanilla Storage — Implementation Tasklist

Living document. Derived from `OVERVIEW.md`. `[x]` = done, compiling and tested; `[~]` = partly done.
`§n` refs point at OVERVIEW sections.

**Toolchain (verified 2026-08-19):** Minecraft 26.2 · NeoForge 26.2.0.63 · ModDevGradle 2.0.144 ·
Gradle 9.2.1 · Java 25 (Temurin 25.0.4). Mod id `vstorage`, group `vstorage`.
Soft dependency: JEI `30.9.0.57` for Minecraft 26.2 (`mezz.jei:jei-26.2-neoforge-api`, compile-only).

> API caution: 26.x renamed a lot vs 1.21.x (e.g. `ResourceLocation` → `Identifier`). Every API
> assumption is verified against the decompiled `net.minecraft` sources pulled by ModDevGradle
> before it is used. Notes land in `docs/API-NOTES-26.2.md`.

---

## Phase 0 — Project foundation

- [x] 0.1 Verify real toolchain versions (NeoForge maven, MDK-26.2-ModDevGradle, JDK 25)
- [x] 0.2 Install JDK 25
- [x] 0.3 Scaffold project from MDK: gradle wrapper, `build.gradle`, `settings.gradle`,
      `gradle.properties`, `neoforge.mods.toml` template, `.gitignore`, `.gitattributes`
- [x] 0.4 Package skeleton `vstorage.*` + `VanillaStorage` main class + client entrypoint
- [x] 0.5 First successful `gradlew build` (proves toolchain + decompile cache)
- [x] 0.6 Dump decompiled MC sources to a searchable location; write `docs/API-NOTES-26.2.md`
- [x] 0.7 Registry plumbing: `VSBlocks`, `VSItems`, `VSBlockEntities`, `VSMenus`,
      `VSDataComponents`, `VSCreativeTab`, `VSTags`
      *(all six deferred registers attached in `VSRegistries.register`; `VSBlocks.registerWithItem`,
      `VSBlockEntities.register` and `VSMenus.register` are the helpers the block tasks build on.
      `VSTags` declares all nine tags OVERVIEW names. Verified by a clean `runServer` boot, which is
      where a bad registry key or a broken component codec would throw.)*
- [x] 0.8 Config skeleton: server config spec (§13.6 strict toggles, soft caps, scan budget)
      *(`VSConfig` — `[strict]` three toggles, `[network]` soft caps + `colorSegregation`,
      `[performance]` scan budget. Registered as SERVER, not common: every value changes gameplay or
      server cost. Generated TOML reviewed against §13.6.)*
- [x] 0.9 CI workflow (build + test on push)

## Phase 1 — Core (playable alpha) §14

### 1a. Graph core (performance-critical, built first) §10
- [x] 1.1 `NetworkGraph` saved data per level, keyed by packed `BlockPos` longs
      *(`NetworkGraphData` + `WiringGraph`. The **wiring** is persisted — our own blocks, exact hooks, and it
      has to survive chunk unload or a network would dissolve when you walk away. **Cluster membership is
      not** persisted: containers belong to other mods, so any saved mirror of them eventually lies; it is
      derived and cached instead. Exclusions are saved, being the one thing nothing can re-derive.
      Verified persisting to `dimensions/*/data/vstorage/network_graph.dat` and reloading intact.)*
- [x] 1.2 Union-find cluster structure + incremental merge on block place
- [x] 1.3 Bounded local re-walk on removal with reachability early-out
- [x] 1.4 Neighbour-update coalescing (one rebuild per tick per affected region)
      *(mutations queue **positions**, not network ids, because ids renumber as later edits land in the same
      tick; `flush()` resolves them once per level tick. Place-then-break in one tick costs no rebuild at
      all. Asserted in `WiringGraphTest`.)*
- [x] 1.5 Cluster membership cache + dirty flags
      *(`ClusterCache`, keyed by link position so settings survive the cluster growing. Cached clusters are
      indexed by the chunk sections they occupy **dilated by one block**, which is what makes the hot path —
      called on ordinary redstone traffic, not just building — a single map lookup that misses.)*
- [x] 1.6 Hub discovery, single-hub invariant, conflict flagging (§3.3)
      *(`NetworkStatus` INERT/ACTIVE/HUB_CONFLICT with no partial-function state, and a chat warning naming
      every conflicting hub at the moment the second one is placed. Red outline rendering waits on 1d.)*
- [x] 1.7 Chunk-load awareness; offline nodes keep last-known contents, never force-load
      *(load state gates item movement, never connectivity — otherwise walking away would fragment your
      network. A cluster rescan stops at the loaded edge and carries unseen members forward rather than
      deleting them, and `ChunkEvent.Load` re-derives clusters reaching into the returning chunk.)*
- [x] 1.8 Benchmark harness: 512 clusters, assert graph update < 50 µs, scan < 0.5 ms/tick
      *(graph half: `ComponentIndexBenchmarkTest` measures place/remove on a 512-cluster network — 0.6 µs place,
      0.23 µs mean remove against the 50 µs budget, asserted under `-PvstoragePerf`.
      Scan half: measured in a real world, because a diff scan's cost is the cost of reading other mods'
      containers and no Minecraft-free test can stand in for that. `vstest`'s `perf.mcfunction` builds 16
      independent clusters, which **saturates the budget** — per-tick cost is capped by `maxScansPerTick`, so
      any network with at least that many clusters pays what the largest one would. Measured **0.095 ms/tick
      warm** against the 0.5 ms budget (the first reading after a world loads is class loading and first
      capability resolution and runs about ten times that, which is why the harness reads it twice).
      `ScanBudgetTest` asserts the structural half — that the per-tick figure does not grow with the network —
      so the bound does not depend on how fast the machine that measured it was.)*

### 1b. Blocks and items
- [x] 1.9 `Storage Trim` — full block, waterloggable, no ticker, blockstate connectivity (§3.2)
      *(no connection properties: a full cube has nothing for them to express, so the state carries only the
      frame material and waterlogged rather than six flags no model would read.)*
- [x] 1.10 `Storage Link` — adopts adjacent container's cluster (§4.2)
- [x] 1.11 `Network Hub` block + block entity (§4.1)
- [x] 1.12 `Storage Terminal` block + block entity (§4.4)
- [x] 1.13 `Tuner` item — container exclusion toggle only, holds no settings (§4.12)
- [x] 1.14 `Storage Chip` crafting component (§4.12)
- [x] 1.15 Wood-variant system as a data component, sneak-scroll cycling (§8)
      *(15 materials as one item: a `wood_variant` data component on the item, an `EnumProperty` on the placed
      block, and a `copy_wood_variant` loot function carrying it back on break — without that last piece a
      cherry trim would drop as oak and the whole system would quietly stop working. Sneak-scroll sends a
      position, not a variant, so the server decides the result. Item icons are single-variant: a
      component-selected item model is a lot of machinery for an inventory square.)*

      **Removed in round 4 (§8.2).** The whole system is gone — the enum, the blockstate property, the data
      component, the loot function and the sneak-scroll — because it was a second appearance system competing
      with facades and facades win on every axis. The row is left standing rather than deleted: it is the reason
      a world saved before round 4 has blocks that change appearance once on load, and the reason sneak-scroll
      was free for the Config Card to take.
- [x] 1.16 Recipes + loot tables + models via datagen (§12)
      *(20 recipes, 4 loot tables, 4 blockstates, 60 block models, 6 item models, 9 tags. `save(output, String)`
      files recipes under `data/minecraft/` — the 15 terminal recipes needed an explicit `ResourceKey`. Verified
      in game: 1605 recipes loaded, and a cherry terminal's drop came back cherry.
      **The models were not actually in the repo until Phase 1 closed**, because the two data generators were
      deleting each other's output — see the note at the end of Phase 1. The client log is where that shows up,
      as `Missing model for variant`, and nothing else complains; worth checking after any datagen change.)*

      **Textures are placeholders**, and after round 4 there are seventeen of them rather than 405: one shared
      base coat plus one role overlay per block (§8.1). They are derived mechanically from the old oak set rather
      than drawn — `docs/TEXTURES.md` records how, and the opacity of each overlay, which is the signal for which
      ones most need real art. Every path the datagen references is already correct, so dropping real art in needs
      no code change.

> **1b is complete.** All four blocks, both items, variants, recipes, loot, models and tags are in and
> verified in a real world by `vstest`'s `smoke.mcfunction`. One bug worth remembering came out of that:
> swapping a trim for a hub in place fires *both* the placement and the removal hook for one position, and the
> naive handling of that dropped the position out of the graph while the block was plainly still there. Fixed
> on both sides so the outcome no longer depends on hook order; the swap is now a case in the smoke test.

### 1c. Item index and routing §5, §10
- [x] 1.17 Per-network aggregate item index + per-cluster slot snapshots
      *(`ClusterSnapshot` keeps three aggregates per item — total, mergeable space, and how much sits in partial
      stacks — rather than a copy of every slot. That is exactly what the two planners ask for, and keeping it
      small is what lets 512 clusters be re-diffed on a budget. The index is per level and keyed by **link
      position**, because network ids renumber whenever the wiring changes and a snapshot must not be thrown
      away because somebody extended a trim run; the network aggregate is summed from snapshots on demand.)*
- [x] 1.18 Synchronous index update for our own operations
      *(`NetworkRouter.execute` refreshes exactly the clusters it touched before returning, so a withdrawal is
      right in the terminal before the next tick and the diff scan has nothing to catch up on.)*
- [x] 1.19 Staggered diff scan for external changes, `maxScansPerTick` budget, adaptive back-off
      *(`IndexScanner`. Round-robin over a cursor rather than a due-time queue — the stagger falls out of the
      cursor instead of being scheduled, so there is no per-tick pass over the network and no queue to maintain.
      Back-off doubles a cluster's wait up to `maxScanInterval` and any change resets it; skipping is bounded so
      a fully backed-off network cannot make one tick walk the whole list looking for work.)*
- [x] 1.20 Insert algorithm: two-pass top-up/new-home, priority sort, stable tiebreak (§5.1)
- [x] 1.21 Extract algorithm: CONSOLIDATE / DRAIN_FULL / NEAREST strategies (§5.2)
      *(both planners are Minecraft-free arithmetic over candidate records, so the order §5 promises is asserted
      by fifteen instant tests rather than by playing the game. `NetworkRouter` is the game-facing half and
      knows only about eligibility and execution — it never decides an order.)*
- [x] 1.22 Per-cluster settings model: priorities, mode, filter, capacity guard, sticky, group (§5.4)
      *(kept in the level's saved data beside the wiring rather than in the hub's block entity: one persistence
      surface is easier to keep correct than two, and settings must not depend on a hub existing — a chest wall
      configured before the hub was placed keeps its configuration.)*
- [x] 1.23 Container-type defaults via `vstorage:priority/*` tags (§5.5)
      *(resolved at query time, never baked into a stored record, so a drawer mod joining
      `vstorage:priority/drawer_like` changes clusters that already exist. A mixed cluster takes the best default
      it contains — a drawer bank with one chest on the end is a drawer bank. Editing a cluster in the Hub screen
      freezes its defaults in as explicit values, which is what a player would predict for a cluster they have an
      opinion about. Furnace-likes are the exception the tags cannot express: they join clusters and their
      contents are listed, but routing never touches them, because a network that drained the coal out of a
      running furnace would be the worst bug this mod could ship.)*
- [x] 1.24 Item reserves, network-wide, with confirm-to-break (§5.3)
      *(the refusal is server-side and the confirmation is a re-send, not a client-side decision — a client that
      never shows the dialog cannot skip the check, and the numbers in it are the ones the server just measured.
      Automation's silent floor and the player's confirmable one are the same arithmetic with a different caller,
      so they cannot drift apart.)*
- [x] 1.25 Safety: reject-never-void, stable sorts, routing inspectability (§5.6)
      *(every routing method returns what it actually moved and the caller keeps the rest; the one code path in
      the mod that destroys an item is an opt-in Void Overflow cluster. A withdrawal that will not fit in your
      inventory is routed back into the network rather than dropped. Every sort ends on the cluster's link
      position, so two equally good targets never alternate between calls.)*

### 1d. Terminal UI + Hub screen (tabs 1, 2, 4) §6, §7
- [x] 1.26 Network sync protocol: full snapshot on open, deltas while open only
      *(one packet shape used two ways, with a count of zero meaning "drop this row" so additions, changes and
      removals need no separate lists. The early-out is the point: an open terminal on an idle network costs one
      comparison of a long per tick, because the index counts **changes**, not scans — a network where nothing
      moved sends nothing however often it is scanned.)*
- [x] 1.27 Terminal menu + screen: scrollable grid, search, sort, withdraw/deposit
      *(**the grid is not made of slots.** Vanilla's slot protocol syncs every slot a menu owns on every change,
      so a grid backed by real `Slot`s would cost per tick in proportion to the size of the network — the exact
      failure mode §10 is written against. Clicking a cell sends an intent instead; the only real slots the menu
      owns are the player's own inventory, which vanilla is already syncing. Search and sort run entirely on the
      client against the synced list, so typing stays instant regardless of server tick rate. Search covers the
      Phase 1 subset — text, `@modid`, `#tag`, `!negate` — with the rest of §7's vocabulary landing in the same
      class in 2.5.)*
- [x] 1.28 Hub menu + screen shell with tab bar
      *(sent whole rather than as deltas, unlike the terminal, and the difference is deliberate: a terminal is a
      live view of a moving thing, a hub screen is a form you open, change something in, and close. Tabs 3, 5
      and 6 are absent from the bar rather than present and disabled — a tab that does nothing is a worse
      promise than one that is not there yet.)*
- [x] 1.29 Hub Tab 1 — Map (2D graph, fill colouring, offline greying, click-to-inspect)
      *(drawn from real world coordinates, so the picture has the shape of the room you built rather than being
      a diagram of it. The wiring list is capped at 4,096 positions and says so on screen when it truncates —
      half a network presented as a whole one would be worse than an honest label.)*
- [x] 1.30 Hub Tab 2 — Priority ladder, drag-to-reorder, multi-select bulk edit
      *(a drop renumbers the whole ladder in steps of five rather than squeezing a value between neighbours,
      which is what makes §6's promise — "drag to reorder, the numbers are written for you" — actually true. A
      row nobody has edited draws its priority dimmer, so "20 because it is a drawer" and "20 because you said
      so" are visibly different states. Each edit is one complete settings record for one cluster, so a drag
      that moves eight rows is eight idempotent messages and there is no half-applied state to recover from.)*
- [x] 1.31 Hub Tab 4 — Reserves table
      *(reserves are per item and network-wide, so the table lists items and shows the floor beside what is
      actually held — "128 reserved" only means something next to "1,024 held".)*
- [x] 1.32 Tooltips on every block/item + in-world actionbar hints (§11)
      *(actionbar hints for the cases that actually confuse people: a link touching no container, a link or
      terminal on a hubless network, a terminal or hub opened on a conflicted one, the soft cluster cap, and
      every Tuner outcome. Item tooltips are driven by translation keys derived from the item id, so adding a
      block adds two language lines and nothing to the code; the one-line description is **always visible** and
      shift adds the mechanics, because for a mod whose blocks look alike the purpose is not the detail.)*
- [~] 1.33 JEI/EMI recipe transfer + search sync (soft dep) (§9.3)
      *(JEI is in and genuinely soft: `VSJeiPlugin` is the only class that names a JEI type, JEI finds it by
      scanning, and nothing else links to it. It ships the two halves that mean anything in Phase 1 —
      **ingredient-under-mouse**, without which JEI's recipe keys do nothing over a grid that is not made of
      slots, and **two-way search sync** through a `SearchBridge` holder so the screen never names a JEI class.
      **Recipe transfer is not here, and that is scope rather than an omission: transfer moves ingredients into
      a crafting grid, and Phase 1 has no crafting grid** — the Crafting Terminal is 3.6, and the handler lands
      beside this one then. EMI and REI plug into the same bridge and are not done.)*

> **`docs/TEST-PLAN.md`** is the manual counterpart to the harness below: every promise as a
> *do this → expect exactly that* row, with a blank column to fill in. It is the thing to run before calling a
> phase done, because most of what this mod claims is a claim about what a player sees. The per-phase plans it
> replaced, and their recorded results, are in git history at `2afac29`.

> **Phase 1 is complete**, with 1.33 partial for the reason given above. A network built out of chests, a link,
> trims and a hub now indexes itself, routes inserts and extracts by priority with filters and reserves, and is
> both used and configured from screens. Two things came out of finishing it that are worth remembering:
>
> * **The two data generators were deleting each other's output.** `runData` (client assets) and `runServerData`
>   (recipes, loot, tags) have to be separate JVM runs, and NeoForge's `HashCache` removes any previously
>   generated file under its output root that the current run did not produce — so whichever ran last wiped the
>   other. It fails completely silently: the log says `removed stale: 57` and looks like tidying, the build
>   succeeds, and the models are simply gone. That is why `src/generated/resources` held only data files despite
>   1.16 claiming sixty block models. Fixed by giving each run its own root, `src/generated/client` and
>   `src/generated/server`, both registered as resource source directories; both now report `removed stale: 0`,
>   which is the tell that they have stopped fighting.
> * **`strict.noAutoClustering` was a config entry that did nothing.** The scanner never read it, so the toggle
>   documented in §13.6 silently had no effect. It now short-circuits the flood fill, which is the whole of what
>   it should mean. `maxClustersPerNetwork` likewise now says something — it warns when a placement crosses it,
>   because a soft cap that never speaks is indistinguishable from no cap at all.

## Phase 2 — UX polish §14
- [x] 2.1 Hub Tab 3 — Flow ("where does this go?", animated routing explanation)
      *(`RoutingExplainer`. **The winners come from the real router run in simulate mode**, not from a second
      implementation of §5 — the chosen clusters and their amounts are literally what a deposit would have done.
      What the explainer adds is the half routing throws away: *why not*, per cluster, as the first rule that
      stopped it rather than whichever check was cheapest to run. Asked on a click, never on a tick. Clicking
      the list runs the same question backwards, which is §6's "where would this come from?".)*
- [x] 2.2 Hub Tab 5 — Groups (named Cluster Groups, bulk assign)
      *(a group is a settings **template its members follow**, not a stamp applied once: editing the group moves
      every cluster in it, which is the whole reason to have groups rather than a copy-settings button.
      Resolution order is group → authored → container defaults. Deleting a group **releases its members**
      rather than leaving them pointing at a name that no longer exists — a cluster that looked configured and
      behaved as if it were not is exactly the mystery §6 exists to prevent. Assignment is two-step (pick rows
      in the ladder, press Assign) because the ladder is where you can already see which clusters you mean;
      "Assign type" is the one-press version for a wall of the same container.)*
- [x] 2.3 Hub Tab 6 — Diagnostics (measured scan cost, rebuild rate, conflicts, offline)
      *(§10's closing promise made real: every figure is measured, not modelled. The scan cost is the scanner's
      own moving average and is **coloured against the 0.5 ms budget**, because a number only means something
      next to the promise it is held against. Rebuilds per minute needed a real sliding window (`RateWindow`) —
      a cumulative counter would report the week a server had been up. Anything the client can derive from the
      cluster list it already has is deliberately not sent: two sources for one fact is how a diagnostics
      screen starts lying. Rows for features that do not exist yet are absent rather than zero.)*
- [x] 2.4 Resizable persisted terminal layout (3–12 rows × 9–16 cols)
      *(drag the grip under the scrollbar. **Per player, not per block** — a data attachment on the player
      (`VSAttachments.TERMINAL_LAYOUT`, copy-on-death), so two people at one terminal each get their own size
      and yours follows you to every terminal you own. Slot positions are final once a menu is built, so
      applying a size means **reopening** the menu: the drag draws an outline of the size it will become and
      sends one packet on release, and the screen carries your search text and sort across the reopen so the
      resize does not feel like a mistake. The panel's width, height and inventory position are all derived
      from the grid by one pair of methods the screen and the menu share, because a disagreement between them
      would put the inventory slots off the panel.)*
- [x] 2.5 Full search syntax: `@modid`, `#tag`, `$tooltip`, `>count`, `!negate`, `*ench`, `>50%`
      *(all of §7's vocabulary in `TerminalView`, still entirely client-side. `$tooltip` **caches rendered
      tooltip text per resource** — building a tooltip runs every component's provider, and doing that for a
      thousand rows per keystroke would undo the reason search is client-side at all. A `>` or `<` that is not
      followed by a number falls back to plain text rather than matching nothing, and `damaged` is a keyword
      that still falls through to a name match so an item with the word in its name is not lost.)*
- [x] 2.6 Non-stackable grouping + durability sort/search
      *(a hundred looted axes are one row with a corner marker; click it and the pile opens in place. Grouping
      happens **after** filtering, so a group's count is the count of what the search actually found rather than
      a number that includes rows the search excluded. Groups are keyed by item, not by resource, so a pickaxe
      group survives the particular pickaxes inside it coming and going. Durability sorts most-worn first and
      puts everything that cannot wear out after it, whichever direction the sort runs.)*
- [x] 2.7 `Armory Rack` — 54 slots, max-stack-1 only, no container items, +25/+25 (§4.13)
      *(**not a network node** — a container, so it clusters by touching like a chest and a link adopts it with
      the rest of the wall. Its filter is one static method reached through `canPlaceItem`, so a hopper, another
      mod's pipe and our own routing all get the same answer. `vstorage:priority/rack` is what makes it +25/+25
      with no configuration. Contents spill on break rather than riding in the item: a rack of netherite
      pocketable as one block would be a different block than §4.13 describes.)*
- [x] 2.8 Keep list + quick deposit (`Space`), pins, hotbar/armour/offhand toggles (§7)
      *(the keep list is enforced **server-side, per slot**, and there is no packet that names slots — a client
      cannot opt out of it by sending a different message. Quick deposit is one action rather than a client-side
      loop of single deposits, so it is one transaction, one sound and one index refresh. The three toggles are
      places (hotbar, offhand, armour) and pins are items, because "my hotbar" is a place whose contents change
      all day while "my compass" is a thing.)*
- [x] 2.9 `Storage Monitor` (§4.8)
      *(**no ticker.** Monitors register themselves with the level's graph on block-entity load and are refreshed
      from the existing once-per-tick pass, and only when the index version moved — one long comparison covers
      every monitor in the level, and an idle network refreshes none of them. Sneak-right-click assigns,
      left-click withdraws a stack, right-click deposits; the count is drawn on the block's own face by a
      renderer that reads only synced state.)*
- [x] 2.10 Trim-click camouflage + facade rendering spike (§8)
      *(**the spike's answer is what made this cheap**: 26.2 hands `collectParts` the level and the position, so
      a wrapper model can look up a per-position donor with no block entity on the trim at all — which matters
      because a trim is the block you place hundreds of. The donor's own model draws, so connected textures and
      biome tint keep working; `createGeometryKey` returns the donor state, so a facaded wall meshes as cheaply
      as the wall it imitates. Facades live in the level's saved data beside the wiring and are sent per chunk
      as it starts being watched. Stripping, swapping and breaking all give the donor block back.)*
- [x] 2.11 Tuner reveal overlay (X-ray outlines for facaded blocks, cluster bounds)
      *(particles rather than a shader pass, which is what §4.2 actually describes and has the practical virtue
      of surviving every change to the render pipeline. Three colours: copper for wiring, **yellow for wiring
      wearing a facade** — the promise that camouflage never hides the network from you — and green for the
      containers a link has adopted. Entirely client-side and entirely derived: wiring is blockstates the client
      has, a cluster is a flood fill it can do itself, so holding the Tuner costs a server nothing.)*
- [x] 2.12 Dye tinting ×16 + `colorSegregation` sub-networks
      *(the colour is a blockstate **and** a saved-data entry, because with segregation on it decides what
      connects to what and connectivity may not depend on a chunk being loaded. It is expressed as one
      `ConnectionRule` on the component index rather than as a special case in each walk, so merging, splitting
      and the re-walk after a removal all obey it. Undyed connects to everything, which is what makes the toggle
      safe to switch on in a built world. Recolouring goes through remove-then-place: a colour change *is* a
      connectivity change, and those two operations already know how to split and merge correctly.)*
- [x] 2.13 `Storage Manual` guide book (§11)
      *(eleven chapters, no book mod behind it. Every line is a translation key, so a pack can rewrite or
      translate the whole thing and a new chapter is one list entry plus two language lines. The item does
      nothing but succeed; the screen is opened from the client's own interaction handler, so no client-only
      class is ever named from common code.)*
- [x] 2.14 Filter editor in the Hub screen — the §5.4 filter model and its use in routing were in from 1.22
      with no way to *write* one, which the first test round found by trying (E10)
      *(a seventh tab: pick a cluster in the Priority ladder, then click items in your own inventory to list
      them, or type `#tag` / `@mod` — the terminal's own vocabulary, learned once. An **empty filter accepts
      everything** whichever mode it is in, so a half-finished edit can never quietly take a chest wall out of
      the network.)*

> **The Hub screen is now all six tabs of §6**, which forced two layout decisions worth remembering. The panel
> is 300 px wide rather than 256, with the player inventory centred rather than left-aligned, because six tabs
> do not fit a vanilla-width screen; and the tab bar sizes each tab to its own label and shares out the
> remainder, so a seventh tab or a longer translation does not clip. The Groups tab's verbs live on the same
> button strip as the ladder's bulk button and are shown per tab rather than always — a button that does
> nothing on the tab you are looking at is noise.

> **First manual test round, 2026-08-19.** 110 rows of `docs/PHASE1-TEST-PLAN.md` run against a real world;
> eleven bugs found, all fixed, written up with causes in `docs/PHASE1-BUGS.md`. Three are worth carrying
> forward as lessons rather than as entries:
>
> * **`enableScissor` transforms by the current pose.** Inside `extractLabels` the pose is already at the
>   panel's corner, so passing screen coordinates clips everything away. It cost the entire Hub screen, and it
>   fails silently — the widgets still draw, so the screen looks half-built rather than broken.
> * **Anything that reads the graph from a placement hook reads it from before that placement.** Mutations
>   coalesce to one flush per tick (§10), so `setPlacedBy` sees the world without its own block. Three separate
>   symptoms — a false "no hub", a missing conflict warning, a cap that never fired — were one cause.
> * **A cache keyed on "touches a member" cannot recover an empty cluster.** The link position has to count
>   too, or a cluster that loses its last container can never find another one.

> **Second manual test round, 2026-08-20.** 110 rows of `docs/PHASE2-TEST-PLAN.md` run against a real world;
> fourteen bugs found and fixed, written up with causes in `docs/PHASE2-BUGS.md`. Four are worth carrying
> forward as lessons rather than as entries:
>
> * **A Minecraft base class named after a thing does not necessarily persist that thing.**
>   `BaseContainerBlockEntity` saves the lock code and the custom name and *not the items*; every vanilla
>   container overrides `saveAdditional` to save its own. The Armory Rack did not, and emptied itself on every
>   chunk unload. Nothing about that is visible until a reload, so every block that holds items needs a
>   "reload the world" row in its test plan.
> * **`Slot#mayPlace` returns true and never asks the container.** A `canPlaceItem` filter therefore applies to
>   capability access and not to the player's own hands, which made the rack refuse blocks from the terminal and
>   accept them from the screen. A container with a rule needs its own menu.
> * **Sneaking with an item in hand means a block's `useItemOn` is never called.** The opt-out is item-side
>   (`doesSneakBypassUse`), so a block cannot claim the gesture back — the Storage Monitor's documented
>   assign gesture was unreachable for its entire life and only `PlayerInteractEvent.RightClickBlock` fires
>   early enough to honour it.
> * **A greedy allocation makes "plans are caps, not promises" a half-truth.** Once the request is met, lower
>   clusters get no step at all, so a cluster that refuses everything it was given strands the items while a
>   chest beside it had room. Carrying a shortfall *between* steps is not the same as being able to find a step
>   that was never planned.
>
> One process note: data generation was re-run twice while a client was open, which left that session with new
> data files and old classes and broke `minecraft:mineable/pickaxe` outright. Three rows of the plan had to be
> invalidated. Regenerate data with the game shut.

## Phase 3 — Automation and crafting §14
- [x] 3.1 `Import Node` (§4.7)
- [x] 3.2 `Export Node`
- [x] 3.3 `Stock Node`
- [x] 3.4 Redstone modes on all nodes (Always/High/Low/Pulse)
- [x] 3.5 `Config Card` four-slot template data component

> **3.1–3.5 together, because they are one block.** `AutomationNodeBlock` is parameterised by a `NodeRole`, so
> the three nodes are one class, one block entity type and one screen; what the role decides is which way items
> travel and *what an empty filter means*, and that asymmetry is the only interesting decision in the lot. An
> **Import Node with no filter takes everything** — that is a hopper, and a hopper that needed configuring first
> would be a worse hopper. An **Export Node with no filter does nothing**, because the other reading is how a
> player empties their whole base into one barrel by placing a block. A **Stock Node** reads only the filter's
> explicit item entries and ignores its whitelist/blacklist mode entirely: a stock list is a list of things to
> keep, and `#logs` names no amount to keep 64 of.
>
> Four things worth remembering:
>
> * **The nodes act on their own and still do not tick.** Each registers with `NetworkGraphData` on load, like a
>   monitor does, and is driven from the one per-tick pass that already existed (§10). A level with no nodes
>   reads `isEmpty` and stops; a node whose interval has not elapsed costs one subtraction, before any
>   capability lookup or neighbour read.
> * **Both halves of a move are probed before either happens.** Rolled-back transactions ask the source and the
>   destination how much they can manage, the smaller answer is moved for real, and anything the destination
>   refused after all goes straight back — §5.6's "reject, never void" applied to the one part of the mod that
>   moves items with nobody watching. The floor is the last resort; there is no path here that deletes an item.
> * **Pulse mode had to be an event, not a level.** `neighborChanged` is the only moment a signal can be known to
>   have *changed*, so a rising edge is recorded as a boolean on the block entity and spent by the next
>   operation. Polling the signal instead would either miss a pulse shorter than the interval or cost a
>   neighbour read per node per tick.
> * **A `#tag` or `@mod` entry on an *export* filter cannot be answered without reading the whole network**, and
>   a blacklist cannot be answered any other way at all — the interesting items are by definition the ones not
>   listed. So that list is resolved at most once per `automation.nodeResolveInterval` (default 100 ticks) and
>   reused in between. An export line that picks up a newly discovered wood type a second late is fine; a
>   network-wide read every eight ticks is not.
>
> `RedstoneMode` is Minecraft-free for the same reason `ClusterMode` is: `allows(powered, pulsePending)` is the
> gate that decides whether a node runs at all, and it is worth unit-testing without a world. Its codecs live in
> `NodeSettings`, which needs the game anyway.
- [x] 3.6 `Crafting Terminal` — 3×3 backed by network, JEI transfer, shift-craft (§4.5)
      *(one block more, but **no second menu and no second screen**: the Crafting Terminal opens the same
      `TerminalMenu` with a `NetworkCraftingGrid` attached, and the panel grows by that section's height. The two
      screens share the frame, the item list, the delta stream, the search, the keep list and every action, so a
      parallel pair would have been that whole file twice over for nine slots — the same reasoning that keeps
      seven tabs in one `HubScreen`.)*

> **What "backed by the network" turned out to mean.** The grid holds **real items**, because a grid whose
> contents are a promise is a grid a player cannot reason about. What the network adds is *refilling*: after
> every craft each partly-emptied input slot is topped back up, per slot rather than per recipe, so a recipe with
> two different ingredients keeps both coming. That one behaviour is what turns a single craft into a repeatable
> one, and shift-clicking the result is just that craft in a loop — the same `ResultSlot#onTake` path a single
> click takes, so remainders, `onCraftedBy` and recipe unlocks cannot drift between the two. Bounded at 64
> crafts: "to the limit of available materials" against a network holding a million logs is not something to do
> inside one packet handler.
>
> Three details worth keeping:
>
> * **Shift-clicking the result had to be intercepted before the deposit path.** A terminal's `quickMoveStack`
>   deposits any slot into the network; reaching the result slot that way would have handed the network a crafted
>   item without consuming a single ingredient. Duplication, from four lines of inherited behaviour.
> * **The pin gesture had to learn what a player slot is.** Shift-right-click pins an item, and it fired on *any*
>   hovered slot — including the nine inputs, where it means nothing and swallowed the click that was trying to
>   place an ingredient.
> * **Closing the screen puts the grid back into the network**, then the player, then the floor. Vanilla drops a
>   crafting table's contents on the ground; a terminal has somewhere better, and it also means there is no way
>   to hide a stack inside a terminal by logging out — the block entity stores nothing.
>
> **JEI transfer picks the items on the client and moves them on the server.** JEI hands over an ingredient per
> slot ("any log") and something has to choose which log; the client is the side that knows what the network
> holds *and* the side that just showed the player a specific item, so it chooses and sends nine concrete items.
> The server re-checks every one against the player's inventory and the network and fills whole sets or nothing,
> so a transfer can never leave eight ninths of a recipe in the grid. The grid *shape* comes from the recipe's
> own `PlacementInfo` rather than from JEI's drawn layout, which would have coupled us to how JEI happens to lay
> a category out.
- [x] 3.7 `Artisan Bench` block + upgrade slots (§4.6)
- [x] 3.8 Crafting planner: recipe tree resolution, node colouring, alternative chips
- [x] 3.9 Planner job execution + reserve-dip confirmation
- [x] 3.10 Upgrades: Sub-recipe, Substitution, Speed ×3, Bulk, Workstation
      *(all five exist and four of them do something today. **Workstation is deliberately inert**: its effect is
      "let the planner use Tool Link stations as steps", and Tool Links are 4.5. `UpgradeSet#workstationSteps`
      already answers the question with both gates — the upgrade and the server's `allowWorkstationSteps` — so
      the Phase 4 work is to ask it, not to add it.)*

> **The planner is the one part of Phase 3 that is genuinely an algorithm, so it is Minecraft-free.**
> `CraftingPlanner` resolves a tree over integer keys and a `RecipeIndex` interface, with cycles, a claim ledger,
> alternatives and a depth limit in it; `VanillaRecipeIndex` is the only class that knows what a recipe is. That
> split is what made eighteen unit tests possible, and two of them are cases that would have been very hard to
> find by playing:
>
> * **A claim is spent.** Two branches wanting the same iron ingot must not both get it, or the plan looks
>   complete and runs dry halfway. The ledger is per-run, and a failed option **rolls its claims back** — without
>   that, the second recipe fails for want of items the first one only borrowed.
> * **An ingredient's alternatives are not a path choice.** "Any log" with only birch stocked has to quietly use
>   birch, so alternatives are always tried in stock order with no upgrade needed. What the Substitution Upgrade
>   governs is switching *recipe*, which is the distinction §4.6 actually draws. Getting this wrong makes a
>   planner that fails on a base with the wrong wood in it.
>
> Three decisions worth recording:
>
> * **A depth limit does not bound a tree.** Nine ingredients at depth 6 is a lot of nodes, so there is a step
>   budget (512) as well, and hitting it marks the plan *truncated* rather than pretending the answer is complete.
>   A truncated plan is never runnable.
> * **Preferences are stored by recipe identifier, not by option id.** Option ids are built by scanning the
>   loaded recipes, so a preference saved as one would silently mean a different recipe after any datapack change.
>   `minecraft:oak_planks` means the same thing forever.
> * **Jobs hold no items and are not persisted.** Every craft takes its ingredients out of the network and puts
>   the result back, so a cancelled job has nothing to drop; and a job's steps name recipes by an id derived from
>   the loaded recipe set, so restoring one across a restart would restore a plan that no longer means what it
>   said. They do survive walking away, because they live on the level rather than in a block.
>
> **The diagram is an indented list, not boxes and arrows.** §4.6 asks for a clickable diagram; in a 200-pixel
> panel a graph would be four items wide before it overlapped, and indentation carries the same structure and
> scrolls. It is an overlay on the terminal rather than a screen of its own for a concrete reason: a second screen
> would close the terminal's menu, and the chips' in-stock counts are read from the item list that menu syncs —
> the server never sends a count it has already sent.
>
> One thing the bench does *not* do: it has no conflict rule. The hub already owns "exactly one of these" (§3.3),
> and several benches simply pool their upgrades, with the clamp in `UpgradeSet` stopping three benches with a
> Speed Upgrade each from adding up to a four-tick step.
- [x] 3.11 `Salvage Bench` block + return formula + hard refusal rules (§4.14)
- [x] 3.12 Three-pane salvage screen (candidates / queue / outcome)
- [x] 3.13 CI invariant test: craft-then-salvage is a loss at every durability level
- [x] 3.14 `vstorage:uncraft` datapack recipe type + Uncraft tab (§4.15)
- [x] 3.15 Salvage automation mode (last, off by default, filter-required)

> **3.11–3.15 together, because the refusals are the feature.** The bench is one block, one screen with four
> tabs and one code path that consumes anything. `SalvageResolver` is the only class that decides whether an item
> may be scrapped, and *automation is a boolean argument to it* rather than a second implementation — otherwise
> the stricter of the two paths is the one that goes out of date. `SalvageExecutor` is the only class that acts on
> that decision, so the preview a player reads and the items the button moves come from the same call.
>
> **The loss invariant needed a clamp the spec does not mention.** §4.14's formula is `count × durability ×
> efficiency`, rounded per config — and with `ceil` rounding at an efficiency of 0.99 that hands back exactly what
> a craft consumed: one ingot in, one ingot out, forever. So the last step of `SalvageMath#materialReturn` is a cap
> at `ceil(consumed) − 1`. With the default floor-and-a-half it never bites; what it buys is that 3.13 is a
> property of the *code* rather than of a particular config file, and the test is therefore exhaustive over every
> count to 64, every durability percentage, every rounding mode and efficiencies through the clamp and past it.
>
> Four things worth remembering:
>
> * **The consumed amount is a `double`, not a count.** A recipe's output is not always one item, so a plank cost
>   a quarter of a log and salvaging one has to reason about the quarter. Dividing the ingredient count by the
>   output count is what stops a recipe making eight of something from treating each one as having cost the whole
>   ingredient list — and `ceil − 1` is what keeps the invariant true for a fractional cost as well.
> * **Nothing on a netherite pickaxe records that it was a diamond one.** The smithing recipes do, so
>   `SalvageIndex` walks the whole smithing set once per recipe reload and *probes* each recipe — hand it the first
>   item of each ingredient and look at what comes out — because `SmithingTransformRecipe` keeps its result private
>   and `SmithingTrimRecipe` computes one. The same pass learns which template makes which trim pattern. Which
>   item *provides* a trim material is a third question, and the link runs the other way: the item registry is
>   inverted through the `provides_trim_material` component.
> * **The yields are computed on the server and sent.** That is the opposite of how the rest of the mod works
>   (§10 puts sorting, filtering and search on the client) and the reason is that since 1.21.2 the client is not
>   sent the recipe set at all. "What does an iron pickaxe cost" is a server-only question, so the *answer*
>   travels. It also makes the preview honest: the numbers on screen came from the resolver call the commit path
>   repeats.
> * **The queue lives on the server and dies with the screen.** The client can ask for a row and ask for the
>   queue to be run; it cannot describe the queue and it cannot describe a yield. Nothing is consumed until the
>   button, so a forgotten queue has cost nothing — which is what §4.14's "no default that destroys an item you
>   did not click" actually requires.
>
> **`vstorage:uncraft` is a real recipe type, not a bespoke JSON loader**, and three things come free that all
> matter: `/reload` works, `neoforge:conditions` works — so a chain naming a mod that is not installed simply does
> not load instead of logging an error every start — and deleting the file deletes the behaviour, which §4.15 asks
> for in as many words. It carries one field the prose implies without naming: `tier_material`, the part that comes
> back **in full**. Vanilla's own chain ships as nine generated files (netherite gear → diamond gear + the ingot),
> which is both the worked example a pack author copies and the reason the Uncraft tab does something with no
> third-party mod installed.
>
> **§4.14 asks for `enabled = false` to take the *recipe* away too**, so `vstorage:salvage_enabled` is a datapack
> condition reading the server config. It is only ever evaluated when a datapack is read — recipes reach a client
> through their stream codec, which never touches it — so a server-only config is safe there in a way it would not
> be anywhere near a screen. A config that has not loaded yet answers *true*: one extra craftable block until the
> next `/reload` is a smaller mistake than taking the block away from a world whose owner never turned it off.
>
> Two loose ends, both deliberate. `SalvageRefusal.HAS_UPGRADES` is defined and never emitted — detecting a
> third-party container's installed upgrades is 4.9's problem, and until then "holds items" covers the case that
> matters. And the automated pass reads `vstorage:never_deposit` rather than a player's keep list, because §7's
> keep list belongs to a player and there is nobody standing at an automated bench to own one.

## Round 4 — changes asked for during Phase 3/4 testing (2026-08-21)

Three of these are behaviour changes rather than fixes, so they are recorded here as decisions:

- **Chunk loading, reversing §3.3's "never force-loads".** `network.forceLoadChunks` (on by default) has each
  network hold loaded every wiring block, every container it has adopted, and the beacon of any Beacon Uplink on
  it. `ChunkKeeper` does it with NeoForge ticket controllers — persisted, owned by the hub, with a validation
  callback that drops everything on load so a ticket can never outlive its reason. The recompute is triggered by
  a graph flush, a real cluster-membership change, or an uplink's beacon changing, never by a tick; the total is
  capped by `network.maxForcedChunks` and printed by `/vstorage graph`. Two things worth remembering: a
  membership *rescan* is not a membership *change* (a chunk that loads and unloads repeatedly invalidates
  clusters without altering them, and counting those would make the walk happen for ever), and a level needs a
  first pass on load — every other trigger is a change, and a restarted server has had none.
- **Craft means craft.** The planner's root node no longer takes from stock, so asking for 32 of something you
  already have queues 32 more. Ingredients still come from stock. OVERVIEW §4.6.
- **Curses are salvageable.** A grindstone cannot remove them, so refusing them made cursed gear permanently
  unsalvageable. Curses-only counts as unenchanted, by the `#minecraft:curse` tag. OVERVIEW §4.14.
- **The planner's amount is a typed field**, not just a stepper.
- Two crashes, both one-liners with wide blast radii: `defineInList` + `List.of` NPEs on a config file that
  predates the section (NeoForge validates missing keys with a null), and `Ingredient#getValues()` throws for
  any modded ingredient, which took down every walk of the recipe list — the Salvage Bench first. API-NOTES §16
  and §18.
- **A terminal that lost its first snapshot could never get another one.** The retry added last round was dead
  code: the server's cooldown compared `now - Long.MIN_VALUE`, which overflows negative, so the first request was
  refused and every one after it too. A Crafting Terminal read "Reading the network" for as long as it was open
  while a plain terminal on the same network drew fine — the drop is a race on open, not a crafting bug. Written up
  in `docs/PHASE4-BUGS.md` with the two other enablers it needed (a `hasSynced` that counted deltas, and a first
  ask a whole second away).
- **`deployJar` now refuses to overwrite the jar while the game is running.** It is not a convenience check: a
  JVM classloads lazily out of the jar all session, so replacing it under a live client corrupts every class not
  yet touched. A whole round of symptoms — "no recipe" for an iron pickaxe, a terminal stuck reading the
  network, `NoClassDefFoundError` on our own inner classes — came from exactly that and none of them were bugs.

## Round 4 continued — the cosmetics rework and cables (2026-08-25)

The four decisions the user made at the end of the round, in the order they had to be built because each changed
the next. Everything here is in and builds; none of it has been in a game.

- [x] R4.1 **One base coat plus a role overlay per block** (§8.1). 27 block textures → 17. A facade now replaces
      the base coat and *leaves* the overlay, so a camouflaged terminal keeps its screen; a face can be hidden;
      and a dyed block tints its frame and keeps its screen the colour it was drawn. The overlay is baked on
      exactly the faces a block is designed with and hiding is a filter over those quads, because six booleans on
      the blockstate would multiply every block in the mod by 64 — and because a block's inventory icon has no
      position to look a per-block mask up for. API-NOTES §29, §30.
- [x] R4.2 **Paint Brush** (§8.3), and every appearance gesture moved onto it. The old "hold the Tuner in your
      other hand to paint" gate is gone with it: the brush *is* the gate, and what happens is decided by the other
      hand — a block facades, a dye recolours, an empty hand toggles the clicked face, sneak strips.
      `NetworkNodeBlock.useItemOn` is final and subclasses override `useNonPaintItemOn`, so a block added later
      cannot silently be unpaintable.
- [~] R4.3 **The face screen** (§8.3) — built in round 5 as R5.5 below: a net of the cube, three copy-from
      scopes and an undo, opened by the brush with its wheel on *Faces*. **Multi-sided is still not built** and
      is the reason this is `[~]` rather than `[x]`: §8.1 bakes the overlay on designed faces only, so drawing
      the marking on every face needs a second model rather than a toggle.
- [x] R4.4 **Cables** (§4.16). Six forms, each extending its full block's own class so "same wiring, no new
      logic" is true by construction. Arms and cuts are per position rather than blockstate properties — six
      booleans would have cost about 23,000 extra blockstates. Cuts live in the saved graph beside the dyes and
      really split a network. API-NOTES §31 (`hasDynamicShape`, whose absence is silent), §32 (a shape may not
      read a client-only class).
- [x] R4.5 **Backpack Dock bracket** (`docs/TEXTURES.md` §4.1). Plate, two arms, a shelf, a matching collision
      shape and no new textures. The pack it holds had already been visible for a feature; this is the silhouette
      it hangs in.
- [ ] R4.6 **Network-item search** — a searchable list of what the network *holds*, wherever an item can be
      picked. The dragging half is done; what is left is a sync path neither `HubMenu` nor `NodeMenu` has, since
      neither is sent the item list. That packet is the real cost, not the widget. Deferred with the UI round.

## Round 5 — the UI Lab, and the two answers it was waiting on (2026-08-25)

Thirteen proposed screens in `docs/dev/ui/mockup.html`, built. The write-up of what landed, what was decided
differently and what is deliberately not built is `docs/PHASE5-UI.md`; this is the checklist form of it. R5.1–R5.4
shipped with the lab; R5.5 and R5.6 are the two the lab could not answer for itself, and they are the ones the
user answered in that document.

- [x] R5.1 **Terminals as detached tiles** (§7, §4.5). Icon rail, two cards, the scrollbar outside the grid's
      well, workstation tiles, the status strip, the crafting section's own header and well, Refill, and an
      eight-row default clamped by `TerminalGeometry.rowsThatFit` so a tall default cannot put the resize grip
      below the bottom of a small window.
- [x] R5.2 **The network item picker** (§6, §9.3) — the lab's one wholly new page, in all four places a filter is
      written. One request per opening, never a subscription (§10).
- [x] R5.3 **Hub, nodes, benches, rack, card, manual** — two-line ladder rows, diagnostics that lead with the
      figures, per-row Keep on a Stock Node (a spec change, §4.7), the node's own rate in its title row, and a
      two-pane manual.
- [x] R5.4 **Refusals in danger colour** on the Salvage Bench's queue rows (§4.14).
- [x] R5.5 **The face screen** (§8.3), and the gesture that opens it. The brush gained a **mode** cycled by
      sneak-scroll — *Wear a block* / *Recolour* / *Faces* — because round 4's gesture set had used every click
      the brush had and a fifth would have collided with the set that shipped. The screen draws a net of the cube
      and carries three copy-from scopes; a copy carries **faces only**, because a facade costs the donor block, a
      dye costs the dye, and a dye is wiring under `colorSegregation` (§3.2). The network scope is **undoable**
      rather than confirmed, one step deep and not saved.
      - Fixed on the way past: **sneak-scroll had stopped existing entirely.** §8.2 deleted the frame materials
        and the whole `MouseScrollingEvent` listener went with them, taking the Config Card's slot cycling —
        which §4.12 documents — with it. Nobody noticed for a round because the feature it was deleted *for* was
        also gone. Restored, with a test-plan row that says to check it rather than assume it.
- [x] R5.6 **Armour and the offhand on a terminal** (§7). The one change in the round that is a new capability
      rather than a new arrangement of an old one, and taken deliberately: the terminal is the screen you stand
      at to reorganise. Five slots in one well in a card under the icon rail, sized to fit inside the inventory
      card's height so the composition — and therefore `rowsThatFit` — is unchanged.
- [ ] R5.7 **Multi-sided overlays** (§8.1, §8.3). The one control on the lab's face page that is not built. It
      needs a second baked model, not a toggle; a button that toggled and did nothing would be worse than its
      absence.
- [ ] R5.8 **The Sophisticated backpack strip's wide button** (§9.1). Left as the three-icon row it is, at the
      user's direction. It is the only lab bullet whose cost is entirely inside somebody else's GUI framework.

## Round 6 — appearance
- [x] R6.1 **The base coat joins itself** (§8.6), at the user's request after looking at Rechiseled's connected
      copper. A run of our blocks draws one continuous frame instead of a stack of framed boxes. One authored
      texture became five; the four extra are derived mechanically by `docs/dev/gen-base-coat-tiles.ps1` and reach
      the atlas through `assets/vstorage/atlases/blocks.json`, so no model file names them and no model changed.
      - **The rule asked for was "same dye and same network", and it turned out to be the same predicate as "same
        dye".** `NetworkGraphData.connects` has no traversal in it for face-adjacent positions, cuts are cable-only
        and cables do not join, and the tile table only consults a diagonal when both of that quadrant's edges are
        already joined — so the diagonal is always reachable by an L of same-dye neighbours. The consequence is
        the reason this is not a §10 problem: **no client copy of the graph, no packet, no re-mesh on a network
        merge.** The argument is written out in §8.6 and the load-bearing half is pinned by
        `BaseCoatTileTest.diagonalOnlyMattersInsideACorner` — if that test ever fails, §8.6 needs the graph after
        all.
      - The neighbourhood is in `PaintedBlockModel.createGeometryKey`, which is the round-4 mistake about the face
        and arm masks waiting to be made a third time. Without it a wall's join lines would be right in one chunk
        and wrong in the next.
      - **Not drawn** at the time — the five tiles were the placeholder 1px border. Drawn since, in R6.3.
- [x] R6.3 **Every texture drawn, by code** (docs/TEXTURES.md §6). The user asked for code-generated art rather
      than image-model art, from a reference they liked (Rechiseled's polished copper) with two changes: the
      diagonal strike quieter, and a nice join between blocks. `tools/generate_*.py` write all 34 files — the five
      base-coat tiles cut from one render of a small wall, sixteen overlays, thirteen items — and
      `docs/texture-preview.png` assembles walls with a port of `BaseCoatTile` so seams show before a client does.
      - **Undyed is copper, as a tint** (`TrimColor.UNDYED_TINT`, §8.5), not copper in the texture: the user's
        pick between the two after seeing both dyed. Block item icons and the rack and dock needed the same
        constant, or they would have been the one grey thing in a copper room.
      - Deleted `docs/dev/gen-base-coat-tiles.ps1` and `tools/placeholder_textures.py`; the second would have
        overwritten six drawn item sprites if anybody had run it.
      - **Not seen in a game yet.** Lane 1E of the test plan.
- [ ] R6.2 **Vanilla containers do not join.** A cluster of chests and barrels is the mod's core metaphor (§3.1)
      but their textures are not ours to redraw, so a trim beside a chest still frames itself. Nothing to do here
      unless the answer is a facade-shaped one; recorded so the asymmetry is a decision rather than an oversight.

## Phase 4 — Reach and integration §14
- [x] 4.1 `Resonator` — 32-block wireless radius (§4.11)
- [x] 4.2 `Wireless Terminal` item + hub linking
- [x] 4.3 `Beacon Uplink` — beacon validation on a slow timer, no per-tick scan
- [x] 4.4 `Echo Anchor` — cross-dimension access

> **4.1–4.4 together, because the four blocks are one question asked four ways: how far does this network
> reach.** `WirelessTier` answers it and is Minecraft-free, so the rules a player would state in a sentence —
> an Echo Anchor does nothing on its own, a Resonator's radius is a sphere, turning `unlimited` off takes
> cross-dimension with it — are fifteen instant tests rather than an expedition to the Nether. `WirelessReach`
> is the game-facing half and reads three sets the graph already keeps by kind.
>
> Five things worth remembering:
>
> * **The link is a hub, not a network id.** Ids are connected-component ids and renumber whenever wiring
>   changes, and unlike a menu an item cannot be handed a fresh one every tick; a hub is placed deliberately, is
>   unique by rule (§3.3), and is the block a player would name if you asked which network they meant. Every use
>   re-resolves it, and a link whose hub has been broken says so rather than adopting whatever network now
>   occupies that position.
> * **The uplink's beacon is a cached answer, and that is not an optimisation.** An open wireless terminal
>   revalidates its reach every tick through `stillValid`, so asking the world would be 164 block reads per tick
>   behind a screen somebody left open — §10's exact failure mode. `UplinkTracker` rechecks on a config timer
>   (100 ticks) and hands every reader a boolean. §4.11 also says the uplink "listens for beacon block updates";
>   it cannot, and the note in that class says why — vanilla block updates travel one block, so a beacon sixteen
>   blocks away losing its pyramid reaches us through no event, and the only hook that would see it costs every
>   block placement in the world to save a handful of reads every five seconds.
> * **`BeaconBlockEntity.levels` is private with no getter**, so "four layers" is re-derived with vanilla's own
>   `updateBase` walk, deliberately identical so the game and the mod cannot disagree about a beacon. What is
>   *not* re-derived is "lit and unobstructed": `getBeamSections()` is public and is empty in exactly that case.
> * **A tier that does not reach still has to say which one it is.** `Result` carries both what reaches and what
>   the network *has*, because "no emitter at all", "walk closer" and "your beacon has been built over" are three
>   different errands, and §4.11 promises the third one by name.
> * **The Resonator was code-complete and unshippable.** It, its config and `WirelessReach` existed with no
>   model, no recipe, no loot table, no lang line and no entry in `mineable/pickaxe` — so it would have placed as
>   a missing-texture cube that took an age to break and dropped nothing. Worth remembering as a *shape* of bug:
>   the model provider validates against the block register, so it fails `runData` rather than `build`, and
>   `requiresCorrectToolForDrops` with no mineable tag means there is no correct tool.
- [x] 4.5 `Tool Link` — 1:1 `MenuProvider` adoption, Workstations tab, remote menu open (§4.10)
      *(one block, no block entity, and **nothing about the adopted station is stored**: which neighbour it took
      is derived from the world on every question, for the same reason cluster membership is (§3.1) — the block
      belongs to vanilla or to another mod, so a saved mirror of it eventually lies. `StationRules` is the
      Minecraft-free half and holds the two tie-breaks that make §4.10's "exactly one" rules stable across a
      reload: the first qualifying face in a fixed order, and the lowest packed position among competing links.
      Eligibility is §4.10's rule verbatim — `state.getMenuProvider(level, pos) != null` — so a modded
      workstation works with no patch and `vstorage:unlinkable_stations` is the exception list; our own network
      blocks are the one hard refusal, because a terminal that opens a terminal is a loop.
      The Workstations view is an overlay on the terminal rather than a screen, on §4.5's reasoning, and the list
      is **asked for, never pushed** — building it reads the world around each Tool Link, so it happens on a
      click and not on a tick. What the sync stream carries is one boolean read straight out of the graph.)*

      **The 64-block ceiling is real and is written into §4.10.** A vanilla station's menu closes itself when the
      player leaves `block_interaction_range` of its block, and that check ends at
      `Player#isWithinBlockInteractionRange` with nothing to hook. `StationSession` therefore raises the
      attribute for as long as the remote menu is open — and the attribute is a `RangedAttribute` capped at 64,
      so a station further off than that is refused with a reason instead of opening and snapping shut. A
      Resonator's radius fits; a dimension-wide uplink does not. Lifting it means mixing into
      `AbstractContainerMenu#stillValid` and `Container#stillValidBlockEntity`, which is a bigger decision than
      this block and is not taken here.
- [x] 4.6 Tool Link XP banking + Claim XP button, 1395-point cap
      *(the bank lives in the level's saved data beside the wiring, not in a block entity on the Tool Link — the
      same call the cluster settings made, and here it also means the block stays entity-free when everything
      else about it is derived. What is banked is caught rather than computed: a grindstone awards its orbs at the
      grindstone, so `EntityJoinLevelEvent` intercepts an orb appearing beside a station somebody has open and
      cancels it. **The first line of that listener is its whole cost when nobody is using a station** — every
      entity in the level passes through it, so "no remote screen open anywhere" is one `isEmpty` and out.
      A full bank **refuses and leaves the orbs in the world** rather than voiding them, and whole orbs only,
      because an orb's value is fixed when it is created; §4.10 now says so.
      The Claim XP button is added to the station's **own vanilla screen** on `ScreenEvent.Init.Post`. Two
      ordering traps in that, both now commented: the bank payload has to be sent **before** `openMenu`, since
      the button is added while the screen is being built; and the terminal's screen closes *between* the two, so
      clearing the session on any container screen closing threw it away a moment before it was used.)*
- [x] 4.7 Furnace-like network feeding through Tool Link
      *(`StationFeeder`, driven from the level tick beside the nodes and the monitors — a level where nobody has
      written a feed filter reads `isEmpty` and stops (§10), and a link whose interval has not elapsed costs one
      subtraction. **A Tool Link with no feed filter does nothing at all**, which is the Export Node's asymmetry
      (§4.7) and for the same reason: the other reading is that placing one block starts emptying your network
      into a furnace.
      Two decisions worth keeping. **The filter is written with a Config Card** — the Tool Link has no screen, the
      card is already how a setup travels, and `ConfigCardItem.exchange` grew a getter/setter overload so the two
      callers cannot drift; only the filter's explicit items count, on the Stock Node's reasoning that `#logs`
      names nothing in particular to smelt. And **the three moves use sides, not slot numbers**: in from above,
      fuel from the side, out from below, which is the hopper convention every furnace-like implements — so a
      modded smelter works with no knowledge of its slot layout, and charcoal can never land in an output slot.
      Both halves of every move are probed before either happens, and what a station refuses after all goes back
      to the network (§5.6). Breaking the block clears its feed list, so a new Tool Link never inherits one.)*
- [x] 4.8 `Backpack Dock` (§4.9)
      *(**a container, not a network node** — the same call the Armory Rack made (§4.13): it clusters by
      touching, a Storage Link adopts it with the rest of the wall, and what makes it special to routing is one
      tag, `vstorage:priority/dock`, at −20/−20. What it exposes as its item handler is *the docked item's own
      handler*, so a pack on the network is the pack's real slots rather than a copy of them — nothing here
      mirrors an inventory, because a second copy of a pack's contents is a second thing that can be wrong.
      **Open-ended by rule, not by mod.** §4.9 named Sophisticated backpacks; the implemented rule is "the item
      exposes `Capabilities.Item.ITEM`", which is the Tool Link's reasoning (§4.10) applied to items — so
      Sophisticated's packs work with no patch, any modded container item works the day it ships, and vanilla
      shulker boxes and bundles work with no third-party mod installed at all, which is what makes the block
      testable and useful on its own. `vstorage:undockable` is the exception list. §4.9 is updated to say so.
      Four things worth remembering:
      **No screen and no menu** — everything a dock has to be told is one filter, and the Config Card is already
      how a setup travels (§4.10), so the block has four gestures and no UI. **Stocking is asked for, never
      scheduled**: a dock that topped its pack up on a timer would be an Export Node with extra steps and would
      cost a level with docks in it work every tick (§10). **Capacity is one item, and that is arithmetic rather
      than flavour** — an item-access handler multiplies its contents by the count in the accessed slot, so two
      packs in one dock would report double and routing would act on a number that is not true. And **an empty
      dock is still a cluster member**, so taking your pack out does not cut the chest wall it stands in half.
      One thing it needed elsewhere: `NetworkGraphData#networkOfContainer`, because a *container* is not a graph
      node and the link that adopted it may be at the far end of a wall. It walks the level's links, which is
      affordable only because nothing asks it on a tick — the note in that method says where the reverse index
      goes if that ever changes.)*
- [x] 4.9 Sophisticated Core API spike → Backpack Terminal Upgrade, swap-button fallback (§9.1)
      *(**the spike is the headline: no shim is needed.** `UpgradeGuiManager.registerTab` takes a third-party
      upgrade's GUI region directly and `UpgradeContainerRegistry` keys it by *our own* item's registry id, so
      there is no allow list to be added to and nothing to re-patch per Sophisticated release. Written up in
      `docs/API-NOTES-26.2.md` §21, along with the Modrinth-maven coordinate that makes the API compilable in
      CI. §9.1's swap button therefore ships **beside** the strip rather than instead of it — a column is the
      right shape for glancing at the network while you build, a terminal for sorting it out — and it carries
      the search text across.
      Five things worth remembering:
      **A soft dependency is not "guard the call site".** The JVM verifies a whole class when it loads it, so
      one method naming `UpgradeItemBase` makes that class unloadable in a game without Sophisticated however
      carefully the branch is guarded. The guard has to live in a class that verifies against vanilla types
      only, with every Sophisticated-typed member behind a static call whose descriptor is vanilla — and split
      again on the dist line, because `UpgradeGuiManager` reaches `AbstractContainerScreen`.
      **The item is registered whether or not Sophisticated is installed, and only the class behind the id
      changes.** Data generation runs with no Sophisticated on its classpath, so a conditional registration
      would mean no model, no language line and no creative entry; worse, an id that exists in one install and
      not the other is a world that cannot be opened in the other. The recipe carries `mod_loaded` instead, and
      the inert form's tooltip says what it needs. Its recipe names the foreign upgrade base through a tag with
      **optional** entries, because an `Ingredient` needs the item to exist and a tag entry is a string.
      **The strip has no menu of ours**, so there is no container id to route by and no `broadcastChanges` to
      push from. It polls once a second with the index version it already has and a server whose index has not
      moved answers with nothing — the same early-out the terminal's deltas have, reached from the other side.
      The security seam that replaces the container id is that the link is read from the upgrade in the
      player's real open backpack, never from the packet.
      **Quick deposit needed Sophisticated's memory slots**, which are a settings category listing slot
      indexes rather than anything visible through an item handler — so §7's "deposits everything except what
      the backpack's own memory slots claim" needed a four-method adapter and could not have been an
      `ItemResource` view. Shift makes the same button empty the player's inventory instead, keep list and all.
      **The reserve confirmation is a second click, not a dialog** (§5.3). A modal over a backpack screen would
      be a modal over somebody else's screen; the refusal is an actionbar sentence and clicking the same row
      again carries the confirmation. The check stays entirely server-side.)*
- [~] 4.10 Sophisticated Storage limited-barrel drawer semantics (§9.2)
      *(the priorities are done: `priority/drawer_like` and `priority/bulk` name Sophisticated's limited barrels
      and its upgraded barrels, chests and shulkers as **optional** tag entries, so §5.5's "+20/+20, drawer-first
      out of the box" actually happens with Sophisticated installed. It never did before — both tags shipped
      empty with a comment saying they were waiting for Sophisticated to join them, which it had no reason to do.
      Honouring the per-slot limits themselves needs no code, because routing goes through the container's item
      handler. **Left:** the controller-claim warning, and reading their display and lock state.)*
- [ ] 4.11 Jade/WTHIT + Curios compat (§9.3)

## Phase 5 — Long tail §14
- [ ] 5.1 `Display Rack` variant
- [ ] 5.2 Fluid clusters (tanks only)
- [ ] 5.3 Datapack priority presets
- [ ] 5.4 Per-player terminal profiles
- [ ] 5.5 Blueprint helpers

---

## Verification harness

The graph's own tests are Minecraft-free and instant, so the game-facing half is checked separately:

- `/vstorage graph` and `/vstorage cluster <pos>` print what the graph believes, and `/vstorage index` prints
  what the item index believes plus its measured cost per tick. Every line is logged as well as replied, so a
  headless run is readable from the log. They are the text form of the Diagnostics tab (§6, tab 6).
- `vstest`'s `smoke.mcfunction` drives a real world through build → cut → hub conflict → resolve → break a
  container → grow the cluster → break the link → a cable run joined to a trim and then split → stock a cluster
  and let the diff scan find it, with the expectation written before each check. Drop it in a world datapack and read the server
  log. **`forceload` first** — `setblock` fails silently in an unloaded chunk, which is how the first run of
  this looked like a mod bug and was not one.
- `docs/dev/vstest/` **is** the datapack, laid out the way the loader reads it: `pack.mcmeta` at its root,
  the functions at `data/vstest/function/{smoke,index,route,perf,perf_report,setup}.mcfunction`, and the load
  tag at `data/minecraft/tags/function/load.json`. Copy the folder into `<world>/datapacks/` and it works.
  It used to be a flat folder of `*-test.mcfunction` files with the install layout described in prose, and the
  file names did not match the ids the load tag and the `schedule` calls use (`smoke-test` vs `vstest:smoke`,
  `perf-report` vs `vstest:perf_report`) — so following the instructions produced a pack that loaded and ran
  nothing, which is exactly what happened.
- `route.mcfunction` exercises §5 for real: `/vstorage insert` and `/vstorage extract` run
  exactly the code a terminal click runs, so insert passes, extract amounts, partial fulfilment and "nothing to
  take, and nothing invented" are all checked in a world rather than only in unit tests. It runs once, because
  it changes what is stored and a second run would be measuring a different world than its expectations were
  written against.
- `perf.mcfunction` + `perf_report.mcfunction` build sixteen independent clusters, which is
  enough to **saturate the scan budget**, and report the measured cost twice: once cold and once warm. The
  second reading is the one to compare against §10. Both index checks are scheduled rather than run inline,
  because the whole point of a staggered scan is that it does not happen the instant a container changes —
  checking immediately would prove nothing either way.

## Open spikes (§13)
- [x] S1 Sophisticated Core API — can a third-party upgrade add a GUI region? (gated 4.9)
      *(resolved, and better than the question assumed: **yes, and no shim is needed**.
      `UpgradeGuiManager.registerTab` registers a third-party `UpgradeSettingsTab` and
      `UpgradeContainerRegistry` keys the container by the upgrade item's own registry id, so a mod Sophisticated
      has never heard of plugs in with no cooperation from it. `registerInventoryControl` is the other half, for
      an upgrade that wants to draw inside the storage inventory area instead. Every signature is recorded in
      `docs/API-NOTES-26.2.md` §21, read against `sophisticatedcore-26.2-1.4.101.2276`.)*
- [x] S2 Facade rendering — quad sampling from arbitrary donor on 26.2's render pipeline (gates 2.10)
      *(resolved, and better than the question assumed: **no quad sampling is needed**. 26.2's
      `BlockStateModel.collectParts` receives the level and the position, so a wrapper model can look up a
      per-position donor and delegate to the donor's own baked model — no block entity on the trim, no copied
      quads, and connected textures and biome tint keep working because the block that owns them does the
      drawing. `createGeometryKey` returning the donor state lets the mesher cache facaded walls as cheaply as
      real ones.)*
- [x] S3 Graph update benchmark — 50 µs on 512 clusters (gates all of 1d)
      *(resolved: incremental weighted merge + early-out reachability walk come in ~100x under
      budget; the structural bound, not just the timing, is asserted in tests.)*

## Carried forward from the August 2026 audit (§13.19–23)

The audit is `docs/CODE-AUDIT-2026-08.md`; what it fixed is in the commits, and what it decided is in §13 of the
overview. These are the boxes it left open.

- [x] A6.1 Reach the four §5.4 settings nothing could reach — sticky, capacity guard, void overflow, extract
      strategy — on the Hub's Cluster tab, with void overflow arming for a second click (§5.4, §6)
- [x] A6.2 Enforce §4.15's "upgrades are never destroyed" through `blocked_by` on the uncraft chain
- [x] A6.3 Read every refusal before the void in `NetworkRouter.insert`; a sticky void sink was voiding what it
      refused (§5.6)
- [x] A6.4 Real gametests behind `runGameTestServer`, which had none at all
- [x] A6.5 §7's "recently added" sort, client-side from the deltas the terminal already receives
- [x] A6.6 The "?" button §11 asks every screen to have
- [ ] A6.7 The Armory Rack's model showing the last few items placed (§4.13)
- [ ] A6.8 Manual chapters for wireless, Tool Links and Sophisticated; book entries linking to their recipe (§11)
- [ ] A6.9 Harnesses for §10's three unbenchmarked targets: 0.5 ms/tick at 512 clusters and 50k items with eight
      terminals open, terminal open-to-interactive under 100 ms, zero allocation churn in the scan loop
- [ ] A6.10 Fill in Sophisticated's own upgrade component id in the backpack uncraft chain's `blocked_by`, once
      it has been read off a running game. Until then that chain blocks on contents only

## Carried forward from the second August 2026 audit (§13.24–26)

The round is `docs/AUDIT-2026-08-ROUND2-BUGS.md`. Unlike the first audit, this one came from re-running that
audit's own mechanical sweeps plus two new ones — dead config keys, and comments that defer work to a phase
that has since shipped. The second of those is where both of the biggest findings came from, and it is worth
saying why it is a cheap check nobody had run: a comment saying "not yet, this is blocked on X" is invisible to
every other sweep, and stops being true silently the day X lands.

- [x] B1 Mark the slots the keep list protects by *place* as well as by item — the amber corner asked only
      `keeps(stack)` while the server also asks `keepsSlot`, so "keep hotbar" protected slots it did not mark (§7)
- [x] B2 A Cancel for crafting jobs. `CraftingJobs#cancelFor` was written and documented as "what the screen's
      Cancel does" and had no callers; breaking the Artisan Bench was the only way to stop a job (§4.6)
- [x] B3 §6 tab 6's last two rows — crafting job queue and uplink/beacon status. Both features had shipped
      phases earlier; the comment explaining their absence was still claiming Tool Links did not exist either,
      forty lines above the Tool Links row (§6)
- [x] B4 The Workstations button tests adoption rather than existence, so a Tool Link that adopted nothing no
      longer puts a button on the terminal that opens an empty list (§4.10)
- [x] B5 Quick deposit is a rebindable `KeyMapping` in its own Controls category rather than a hardcoded
      `GLFW_KEY_SPACE` — the mod had no key mappings at all (§7)
- [x] B6 §7's deposit trail: item particles from the terminal to the receiving cluster, with the
      `routingParticles` switch §7 names. Bounded per gesture rather than per insert (§7)
- [x] B7 The reserve gametest commits its extract and reads the chest back, instead of asserting a simulation
- [x] B8 `RateWindow` clears on a backwards jump in game time instead of freezing with a high-water mark it
      cannot reach, plus the eleven tests the class never had
- [x] B9 A bare search prefix (`@`, `#`, `$`, `*`, `>`, `<`) is a term still being typed and matches everything,
      rather than four prefixes disagreeing about what it means (§7)
- [ ] B10 **Make the Workstation Upgrade do something.** It is craftable, modelled, advancement-ed and inert;
      `allowWorkstationSteps` is a documented config key nothing reads. Needs `VanillaRecipeIndex` widened past
      `CraftingRecipe` and a `CraftingJobs` step that runs at a Tool Link rather than at the bench (§4.6, §4.10)
- [ ] B11 Narration strings and full keyboard navigation for the terminal (§7). Cannot be inherited: the grid
      is deliberately not made of vanilla slots, so vanilla's slot narration does not cover it
- [ ] B12 Re-run the unreachable-public-method sweep in CI. It found the first audit's headline bug and two of
      this round's, and 25 further dead accessors nobody has to read past yet
