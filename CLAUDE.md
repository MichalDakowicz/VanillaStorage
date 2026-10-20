# Vanilla Storage — working notes for Claude

Read this first, then `docs/OVERVIEW.md`. This file is about *how to work in the repo*; the overview is about
*what the mod is*. When the two disagree about behaviour, the overview wins and this file is out of date.

## What this is

A NeoForge mod, id `vstorage`, for **Minecraft 26.2 / NeoForge 26.2.x**, Java 25. Vanilla-styled logistics:
chests and barrels that touch each other are one storage cluster, a link block puts a cluster on the network,
trims bridge clusters, one terminal searches and withdraws and deposits and crafts against all of it. No energy,
no storage disks, no machines — those are hard non-goals, listed in OVERVIEW §1.

Two promises shape almost every design decision in the codebase, and breaking either is a bug even when the
feature works:

- **§10 — it must never be the reason a server lags.** Nothing walks the network per tick. Mutations append to
  a queue drained once per tick; the item index is a staggered diff scan with a config budget; blocks that act
  on their own (automation nodes, the salvage bench) are driven from *one* per-level pass over a small position
  set rather than from tickers of their own. A level with none of them does one `isEmpty` check.
- **§5.6 — reject, never void.** No code path deletes a player's item. Insert refuses; extract returns what it
  could not place; the floor is the last resort. If you write a branch that drops an item on the ground, say in
  a comment why the alternatives were worse.

Package map, roughly: `network/` and `network/graph/` the connectivity graph, `index/` the item index and its
scanner, `routing/` insert and extract planning, `settings/` the per-cluster and per-node records, `menu/` and
`client/screen/` the UI, `block/` and `block/entity/` the world, `crafting/` the planner, `salvage/` §4.14–15,
`automation/` node arithmetic, `compat/jei/`, `data/` the generators, `registry/`.

## The docs folder

| File | What it is for |
| --- | --- |
| `docs/OVERVIEW.md` | **The spec.** Numbered sections (§4.7, §5.5, …). Code comments cite these; keep the citations true. Behaviour questions are answered here, not by reading code. |
| `docs/TASKLIST.md` | Living checklist derived from the overview, by phase. `[x]` done, `[~]` partial. Update the boxes when you finish something. |
| `docs/API-NOTES-26.2.md` | Every 26.2 API fact that was *verified against decompiled sources* rather than remembered. 26.x renamed a great deal (`ResourceLocation` → `Identifier`, and much more). **Add to it whenever you check a signature.** |
| `docs/TEST-PLAN.md` | **The** manual test plan, filled in by the user in a real game. One file, three lanes (smoke / never-tested backlog / regression). The **Result** column is the user's writing — do not edit or reorder existing rows; moving them invalidates results already recorded. It replaced eight per-phase plans whose 675 rows nobody had time for; if you add rows, add them to a lane, and keep the count something a person can finish in a sitting. |
| `docs/PHASE*-BUGS.md` | The write-up of what a test round found: what happened, why, what changed, and an explicit "not fixed, and why" section. One per round. |
| `docs/TEXTURES.md` | The complete texture inventory: every block, every face, which slot it fills, and the four blocks that would be better as models than as cubes. Derived from `data/VSModels.java` and the three model templates rather than kept by hand — if a block is added and this is not updated, this file is what is wrong. |
| `docs/dev/vstest/` | A **ready-made datapack** of smoke/route/perf/setup functions for things that need a live world. Copy the folder into `<world>/datapacks/`; nothing is renamed on the way in. Per-function notes are in each file's header comment. |

**Working a test round** — this is the main loop of the project:

1. Read the test plan's Result column. Group the failures by shared prefix before diagnosing anything: when a
   whole section fails at once, suspect the code they all pass through. (Phase 3's entire automation half was
   one overflowing subtraction.)
2. Separate *defects* from *design requests*. "It does X and X is wrong" is a bug. "It does what the spec says
   and the spec is wrong" is a decision — make it, say so, and update the spec. "It should also do Y" is a
   feature; say which it is rather than silently doing or not doing it.
3. Treat `cant check` and blank rows as **not results**. They are usually blocked by an earlier failure, and
   they need re-running, not explaining.
4. Fix, then write the round's `PHASE*-BUGS.md`, including everything not fixed and why. The user reads that
   section; do not use it to quietly decline work.

## How to code here

The house style is unusual and deliberate. Match it.

- **Comments explain *why*, at length, and never *what*.** Every non-obvious decision carries a paragraph
  saying what the alternative was and why it lost. Class javadoc states the class's job and its one or two
  load-bearing invariants in bold. If a fix corrects an earlier mistake, the comment says what the mistake was
  — those notes are how the next round avoids re-introducing it.
- **Cite the spec.** `(§4.7)`, `(OVERVIEW §5.6)`. If you implement something the overview does not describe,
  either add it to the overview or say in the comment that it is undocumented.
- **Keep game-free logic game-free.** Anything that is really an algorithm — graph connectivity, routing order,
  the crafting planner, node arithmetic, salvage maths — lives in a class with no `net.minecraft` imports so it
  can be unit-tested instantly. When you find a bug in one, the fix comes with a test. Look at
  `automation/NodeMath.java` + `NodeMathTest` for the shape.
- **Never guess a 26.2 signature.** Check it. See "Verify" below, and write what you found into
  `API-NOTES-26.2.md`.
- **For a third-party mod, read its source repository, not its jar.** Decompiled bytecode answers "what is the
  signature"; it is very poor at "why does nothing happen", because the thing you need to see is usually a
  silent early-return in a method you had no reason to open. The Sophisticated integration cost three rounds of
  `javap` before the source made the shape obvious — real parameter names, comments, and neighbouring gates that
  only read as significant with the surrounding code in front of you.
  `https://github.com/P3pp3rF1y/SophisticatedCore` (branch `26.2`), and the same author's `SophisticatedStorage`
  and `SophisticatedBackpacks`; JEI is at `https://github.com/mezz/JustEnoughItems`. `curl` the raw file, do not
  clone. Use `javap` for the *shipped* jar only when the question is whether the installed build matches the
  source you read.
- **Prefer the smallest change that actually fixes it.** But when a report says the *specification* is wrong,
  changing the specification is the fix — do it and record it, rather than explaining the behaviour a second
  time.
- Formatting: 4 spaces, ~120 columns, `this.` on instance members, `final` on fields that are.

## Verify

Fastest useful loop, in order:

```bash
./gradlew compileJava              # ~3s warm. Do this after every edit.
./gradlew test                     # Minecraft-free unit tests. Also fast.
./gradlew test --rerun-tasks       # when you need to see the test names again
./gradlew build                    # full, includes datagen consistency
./gradlew runData runServerData    # regenerate models/blockstates and tags/recipes/loot
./gradlew runClient                # a real client, JEI included (localRuntime)
./gradlew runGameTestServer        # headless gametests, namespace vstorage
```

`-PvstoragePerf` enables the opt-in timing assertions in the perf harness; without it they are skipped so a slow
machine cannot fail an ordinary build.

**Checking an API signature** — always do this rather than trusting memory. The decompiled sources are in the
ModDevGradle/NeoForm caches. On Windows, `Expand-Archive` chokes on the Minecraft sources jar, so use .NET:

```powershell
$jar = "$env:USERPROFILE\.gradle\caches\neoformruntime\intermediate_results\mergeWithSources_*_output.jar"
Add-Type -AssemblyName System.IO.Compression.FileSystem
$z = [System.IO.Compression.ZipFile]::OpenRead((Resolve-Path $jar))
$e = $z.Entries | Where-Object { $_.FullName -eq 'net/minecraft/world/level/block/Block.java' }
[System.IO.Compression.ZipFileExtensions]::ExtractToFile($e, "$env:TEMP\Block.java", $true); $z.Dispose()
```

Then grep the extracted file. `docs/API-NOTES-26.2.md` has the same recipe and the facts already gathered.

**After changing data generators** (`data/VSModels.java`, `VSRecipes.java`, `VSBlockTags.java`, …) run
`runData` and `runServerData` and commit `src/generated/`. Never hand-edit `src/generated/`.

⚠ **Do not run datagen while a dev client is open.** Phase 2 lost three test results to it: the client had the
new generated data and the old compiled classes, `minecraft:mineable/pickaxe` failed to load entirely, and
nothing in the world could be mined. If a test result mentions blocks not dropping or being unbreakable, ask
whether datagen ran under a live client before believing it.

## Test

Three layers, and each exists because the layer above it cannot cover that ground:

1. **JUnit, no Minecraft** (`src/test/java`) — the algorithms. Instant, so it is where regressions get pinned.
   A logic bug found in a test round should leave a test behind.
2. **Gametests** (`runGameTestServer`, namespace `vstorage`) — anything needing a live world. **There are thirty-three**
   (`gametest/VSGameTests.java` and thirty-three `test_instance/` files), so a green run is a floor and not
   coverage. The runner reports thirty-four, including the built-in Minecraft test. The backpack slot test skips
   when Backpacks is absent; `runGameTestServer -PvstorageSophisticatedTests` copies the Sophisticated jars from
   `mods/` into a separate test directory and requires Backpacks. The optional `vstorageSophisticatedModsDir`
   property selects a profile's dependency directory, including Easy Anvils, PuzzlesLib and Curios. Ordinary tests use `build/gametest`, without
   the dev client's mods or saves. This line said "exactly one" for
   three phases while there were none at all, and `runGameTestServer` passed the whole time — if you add one,
   update the number, and if the number looks suspiciously round, grep before believing it. The framework is
   data-driven in 26.2 and has one trap that costs an afternoon; see `API-NOTES-26.2.md` §23.
3. **The manual test plan** (`docs/TEST-PLAN.md`) — the user, in a real game, with a real build. This is
   where almost every real bug has actually been found, because the failures are in placement, rendering,
   gestures and timing rather than in arithmetic.

Two rules that come out of the history:

- **Every block that holds items needs a "reload the world" row.** An Armory Rack lost its whole contents on
  chunk unload for a round, and breaking it dropped everything correctly the whole time — because breaking it
  never went through serialization.
- **Report faithfully.** If something was not tested, say it was not tested. If a fix is a hypothesis (the
  symptom was intermittent, the cause is inferred), label it as one. The bugs docs do this and it is the reason
  they are useful.

## Git

**Standing authorisation: branch, commit, and open PRs on your own, without asking.** Do it as part of finishing
a piece of work rather than waiting to be told.

- Git user is `Michu`. Never add a `Co-Authored-By: Claude …` trailer, a "Generated with Claude Code" line, or
  any other attribution to commits or PR bodies. The commit history is the user's.
- Work on a branch, not on `main`. Name it for the work: `fix/phase3-node-interval`, `feat/typed-upgrade-slots`.
- Commit in coherent pieces — one fix or one feature per commit, with the *why* in the body when it is not
  obvious from the subject. The bugs docs are the long form; the commit body is the short form of the same
  reasoning.
- `./gradlew build` passes before you commit. A commit that does not compile is worse than no commit.
- Use `gh` for PRs. The PR body says what changed, what it fixes (test-plan row ids where they apply), and what
  still needs testing in a real game.
- Force-push, hard reset, and history rewriting still need asking.

## Session conventions

- Portion recaps and test checklists identify Cellar tasks using the user's exact original task names, preserving
  spelling. Include the entry ID beside each name and map test steps to those entries so the user can find them.
- The user runs the game and reports results; you do not have a client. Anything that needs a running world goes
  back to them as a test row, not as an assertion that it works.
- When a report is vague ("it doesn't work"), ask what the screen actually did before theorising. "The panel is
  stuck saying *Working it out…* and only the stepper responds" is a diagnosis; "the crafting process doesn't
  work" is a symptom that fits ten causes. One clarifying question saved a round of guessing in Phase 3.
