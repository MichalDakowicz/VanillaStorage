# August 2026 audit — what was fixed, and what was not

The round's findings are in `CODE-AUDIT-2026-08.md`. This is what happened to them.

Unusually for one of these documents, **no test round produced it**. It came from reading all 210 source files
against the section of `OVERVIEW.md` each one cites, and from three mechanical sweeps: unused imports,
unreachable private methods, and unreachable *public* methods. The last of those is where the biggest finding
came from, and it is worth saying why, because it is a cheap check nobody had run: a `with…` method on a settings
record that nothing calls means a setting nothing can set.

`./gradlew build` and `./gradlew runGameTestServer` both pass. Everything below is either verified by a test or
explicitly labelled as needing a real game.

---

## 1. Four documented settings could not be turned on — `[fixed]`

**What was wrong.** `ClusterSettings` carries the nine fields §5.4 lists. Routing honoured all nine, the codecs
saved all nine, `ClusterSettingsPayload` carried all nine — and the Hub screen wrote four of them. `withSticky`,
`withCapacityGuard`, `withVoidOverflow` and `withExtractStrategy` were called from nowhere in the entire
codebase.

So: sticky ("the arrows chest") did not exist. The capacity guard did not exist. Void overflow could not be
switched on, which means §5.4's cobble sink did not exist and the double confirmation it asks for had nothing to
confirm. And `ExtractStrategy` had three values of which two, `DRAIN_FULL` and `NEAREST`, were unreachable —
every cluster in every world sat at `CONSOLIDATE` for the life of the world, because that is what
`ClusterSettings.DEFAULT` says and nothing could change it.

**Why it was invisible.** Every one of them worked. There is no error, no warning, no log line and no wrong
answer anywhere — the code is correct and the door is missing. A manual test plan cannot find this, because a
test plan is written from the spec and the spec's answer to "how do I set sticky" was "in the Hub screen", which
is where a tester would look, fail to find it, and reasonably assume they had missed it.

**The fix.** They go on the Hub's per-cluster tab, which already tracked one inspected cluster and already edited
that cluster's filter — so it was two thirds of the answer already. The tab is renamed from *Filter* to
*Cluster*, because it is now the whole of §5.4 rather than one field of it. One line, four chips: sticky and void
toggle, the guard steps up on left-click and down on right-click (shift for one instead of nine), the strategy
cycles.

Void overflow **arms before it fires**, which is §5.4's double confirmation. Not a modal: the Hub screen has no
dialog layer, and building one for a single boolean would be a lot of machinery whose only job is to stand in the
way. The chip turns amber, says "click again to void", and disarms itself after two seconds and on leaving the
tab — so a click left behind by a distracted player is not a promise. Turning it *off* is one click, deliberately:
making it hard to stop deleting items would be the confirmation working backwards.

**Needs a real game.** All four. The routing behind them has always been exercised; what is new and untested is
the strip's hit-testing, and in particular that the guard's two halves and the four chips' x-ranges land where
they look like they land at every GUI scale.

## 2. A sticky void sink voided what it refused — `[fixed]`

`NetworkRouter.insert` recorded a cluster as a void sink *above* the sticky check that then dropped it from the
candidate list. A cluster that was both sticky and a void sink, and did not already hold the item, therefore
refused the item and destroyed the leftover anyway.

A refusal that voids is the precise opposite of §5.6, and the comment sitting above the check had already made
the argument that catches it — that `voidOverflow` must be read *after* mode and filter, so that a void sink with
a cobblestone filter voids cobblestone and nothing else. Sticky belongs in that list and was on the wrong side of
it. The comment now states the general rule rather than the two cases somebody remembered.

Unreachable in play, because of finding 1 — which is the only reason this is not the top of the document.

## 3. §4.15's "one hard rule" was half-enforced — `[fixed]`

§4.15: *"Contents and upgrades are never destroyed."* `SalvageRefusal.HAS_UPGRADES` existed, had a language
string ("Remove its upgrades first"), and **was returned by no code path**. `sharedRefusal` checked contents via
`minecraft:container` and `minecraft:bundle_contents` and nothing else, so an Uncraft of a backpack with upgrades
still installed destroyed them.

**Why the fix is data and not code.** Contents generalise; upgrades do not. A Sophisticated backpack keeps its
installed upgrades in a component of Sophisticated's own — I read their `ModCoreDataComponents` and
`ModDataComponents` and it is registered in neither, because upgrades are reached through their storage wrapper —
and this mod may not name a Sophisticated type in code that runs without Sophisticated installed (API-NOTES §20
on why that is a class-loading rule and not a style preference). So the uncraft chain now carries `blocked_by`, a
list of component ids that must be absent, which is also exactly the shape §4.15 already asked for: the chains
are datapack recipes so that a pack author can add one for modded gear, and now they can say what their gear must
not be carrying too.

**Not fixed, and this is the honest half.** The shipped chains list the two vanilla item-holding components.
**Sophisticated's own upgrade component id is not among them**, because I could not read it off the source and a
guessed id is worse than none — it would block nothing while looking like it worked. Until somebody reads the
real id off a running game (`/data get` on a backpack with an upgrade in it), the backpack chains block on
contents only, which means **the original bug survives for a backpack that has upgrades but is empty**. That is
tracked as TASKLIST A6.10 and it is the one item in this document that is not finished.

## 4. There were no gametests at all — `[fixed]`

`build.gradle` has pointed `runGameTestServer` at the `vstorage` namespace since Phase 1, and `CLAUDE.md` said
*"there is exactly one of these so far, which is worth knowing before treating a green run as coverage."* There
were **zero**. `runGameTestServer` had been passing for three phases by starting a server.

Two now exist, both chosen for being things the JUnit layer provably cannot reach:

- **`insert_rejects_when_full`** — §5.6. `InsertPlanner` is unit-tested and cannot answer this: it plans against
  *reported* capacities, and the case worth testing is a real container refusing what its capacity implied. The
  test asserts both halves, that nothing moved *and* that nothing was voided; asserting only "moved zero" would
  pass a router that had quietly destroyed the stack, which is the bug a live test is for.
- **`extract_leaves_reserve`** — §5.3. The arithmetic is unit-tested; that a real extract consults it against a
  real chest's contents was not.

Two things learned worth recording. The framework is data-driven in 26.2 and `TestFunctionLoader.registerLoader`
— which looks like the entry point — cannot work from a mod, because `TEST_FUNCTION` is bootstrapped from
`BuiltInRegistries`' static initialiser before any mod constructor runs; the symptom is the tests being found and
then failing with "missing test function". That is API-NOTES §23. And the reserve test failed on its first run
taking zero, because filling a chest by hand leaves the index unaware — which is exactly what a player emptying a
chest does, and §10's answer is a scan that has not run yet in the tick a test builds its world in. A genuinely
useful failure to have seen: it is the shape of every "the terminal shows the wrong count" report.

`CLAUDE.md`'s claim is corrected, and says what happened, because the stale number is the reason nobody looked.

## 5. §5.5's headline drawer behaviour did not happen — `[fixed]`

`vstorage:priority/drawer_like` shipped as `{"values": []}`, with a comment saying it "waits for Sophisticated
Storage's limited barrels or any other mod's drawers to join it". They never would: Sophisticated has no reason
to know our tag exists. So §5.5's first promise — limited barrel at **+20/+20**, "drawer-first out of the box" —
did not happen in a game with Sophisticated installed. A limited barrel sat at 0/0 like a vanilla chest, and the
whole zero-configuration story was carried by §5.1's top-up pass alone. `priority/bulk` was empty for the same
reason, so §5.5's +10/+10 row did not happen either.

Both tags now name Sophisticated's blocks as **optional** entries (API-NOTES §22), so a game without
Sophisticated still loads one tag file rather than an error. The vanilla-tier Sophisticated barrel and chest are
deliberately left out of `bulk`: they hold a chest's worth and belong at the 0/0 baseline beside the block they
copy.

**Needs a real game**, with Sophisticated installed, and it is the highest-value row in this document to test:
place a limited barrel next to a chest, deposit something the barrel already holds, and it should go to the
barrel. What cannot be verified from here is whether the block names are right — they are twelve wood families
plus four metal tiers, written from their registry naming convention, and an optional entry that is misspelled
fails silently by design.

## 6. Two of §7's six sorts did not exist — one `[fixed]`, one `[spec changed]`

§7 lists *Name / Count / Mod / Recently added / Durability / Cluster order*. Four existed.

**Recently added is now implemented**, client-side. A timestamp on the index would mean a field on every row on
the wire and a first-seen map on the server — §10's budget spent on a sort order — and the terminal is already
handed a delta every time anything changes, so the arrival order is information it has for free. What that makes
the sort mean is "recently added as far as this screen has seen", which is the more useful reading anyway: a row
that has not moved since you opened the terminal is not recent to *you*. Only a row that grew counts as arriving,
so the stack you just withdrew does not jump to the top.

**Cluster order is removed from the spec.** It needs every row to carry which cluster it lives in, and the
terminal deliberately syncs a network-wide aggregate with no per-cluster breakdown — §10's target of 50k items
across eight open terminals is the reason it does not. A sort order is not worth spending that. The Hub's Flow
tab already answers the same question properly, per item, on demand. Recorded as §13.21 rather than left as a
line the spec asserts and the code does not.

## 7. No screen had the "?" §11 promises — `[fixed]`

§11: *"every screen has a '?' that opens the relevant page."* The manual was reachable only by right-clicking the
item. The Hub, the terminal, the Artisan Bench and the Salvage screen now each have one, top-right.

It takes a chapter **by name**, not by index, so a screen naming a chapter cannot silently start pointing at the
wrong one when the list is reordered; and it carries the calling screen, so closing the book hands you back to
what you asked from rather than to the world. One helper on `VSPanel` rather than four copies of the geometry.

While doing it: §11's chapter list in the spec had eleven entries and the book has fourteen, in a different
order. The spec now lists the fourteen that exist. Three subjects it promises — wireless, Tool Links, the
Sophisticated integration — have no chapter at all; that is written down rather than fixed, along with "every
book entry links to the recipe", which is also absent.

## 8. Dead code and one quadratic loop — `[fixed]`

- `NetworkHubBlock.warnConflict` and `StorageLinkBlock.hint`: unreachable, superseded by `PlacementNotices`.
  Removed, with four and one now-unused imports.
- `NetworkRouter.execute(…, boolean inserting)`: every caller passed `false`, so the insert branch was a second
  implementation nobody exercised. Renamed to `executeExtract` and the branch dropped.
- `NetworkRouter.extract` rescanned its candidate list for the top priority *per candidate* — O(n²), about 131k
  comparisons per withdrawal at §10's 512-cluster target, inside the 0.5 ms/tick budget that target is about.
  Now a carried local.
- `NodeRole.acceptsPatternEntries` existed to express §4.7's "a stock list needs real items" and was called from
  nowhere; the rule was enforced only by `runStock` reading `items()` and ignoring the rest, so a player could
  type `#logs` into a Stock Node, watch it appear in the list, and never learn why nothing was stocked. It now
  refuses at the point of typing, with a line saying so.
- Ten unused imports across five files, and `java.util.Map` imported twice in `TerminalView`.

---

## Not fixed, and why

**The Armory Rack's model does not show its contents.** §4.13 promises "the model displays the last few items
placed (a sword, a bow, a helmet on pegs), so a wall of racks reads as an armoury rather than as a wall of
identical blocks", and the rack is a static model — the mod registers exactly one block entity renderer, for the
Storage Monitor. TASKLIST 2.7 is `[x]`, which it should not be. Left because it is a renderer plus a synced
"last few items" list plus model work, which is its own piece rather than a line in an audit; the spec now says
"still to do" instead of describing something that does not happen.

**§4.13 also promised the rack a "camouflageable back face"** and §8's facadeable list never included it. That
one is resolved in the spec rather than in code: §8's list is the deliberate one, and a rack is furniture you want
to recognise rather than hide.

**Sophisticated's controller-claim warning and display/lock reading** (§9.2) are still missing. Tracked as 4.10,
now `[~]` rather than `[ ]` since the priority half landed. Not attempted here: both need reading their
controller API properly, which is a session with their source rather than a fix.

**Three of §10's four benchmarked targets have no harness.** Only the 50 µs graph update does
(`ComponentIndexBenchmarkTest`, and it asserts the structural bound as well as the timing, which is the better
half). The 0.5 ms/tick at 512 clusters and 50k items with eight terminals open, the 100 ms terminal
open-to-interactive, and the zero-allocation scan loop are all unmeasured. §10 says "benchmarked in CI" and for
three of them that is not true. Left because each needs a harness that can stand up a populated network, which is
the same infrastructure the new gametests only just started; A6.9 tracks it.

**Jade/WTHIT is absent**, so §4.2's "shows the cluster's item count on hover (Jade/WTHIT)" is unfulfilled — but
by a Phase 4 task (4.11) that is honestly open, not by an oversight.

**The Sophisticated debug probe stays.** `SophisticatedHooks.onStorageOpened` logs once per game what the
storage says about our upgrade item, and the audit called it leftover scaffolding to remove before merge. It is
still there deliberately: the last five commits on this branch are an unresolved investigation into why the
upgrade slot refuses the item, and deleting the instrument while the fault is open would cost the next session
the thing it needs most. It should go when that bug closes.

---

## What to test in a real game

In rough order of how likely a failure is, and how much it matters.

| # | What | Why it needs eyes |
| --- | --- | --- |
| 1 | With Sophisticated installed: deposit into a wall containing a limited barrel that already holds the item | Finding 5. The block names in the tag are written from a naming convention and fail silently if wrong |
| 2 | Hub → Cluster tab: toggle sticky, step the guard up and down, cycle the strategy | Finding 1. New hit-testing; check the chips' x-ranges at several GUI scales |
| 3 | Hub → Cluster tab: click Void once (should arm and say so), wait three seconds (should disarm), click twice (should switch on), click once more (should switch off) | Finding 1. §5.4's double confirmation, and the part most worth getting wrong |
| 4 | Set a cluster sticky, then deposit something it does not hold | Finding 1 end to end — the setting now exists, so the routing branch is reachable for the first time |
| 5 | Set a guard of 9 on a single chest, then fill it from the terminal | Should stop nine slots short |
| 6 | Uncraft a backpack that holds items | Finding 3's contents half, which is the half that works |
| 7 | Uncraft an **empty** backpack that has an upgrade installed | Finding 3's unfinished half. **Expected to wrongly succeed** — and if it does, `/data get` the backpack and put the upgrade component's id in the chain's `blocked_by` |
| 8 | Terminal: sort by Recently added, then have a hopper feed something in | Finding 6. New rows should appear at the top; a withdrawal should not |
| 9 | The "?" on the Hub, terminal, Artisan Bench and Salvage screen | Finding 7. Each should open its own chapter and come back to the screen on close |
| 10 | Type `#logs` into a Stock Node's box | Finding 8. Should refuse with a line, not accept it silently |
| 11 | Reload the world with a cluster set sticky / guarded / voiding | These fields have always serialised, but nothing has ever written them, so this is the first time the round trip has been exercised at all |
