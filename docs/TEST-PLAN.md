# Vanilla Storage — the test plan

One plan, replacing the eight that came before it. Those had 675 rows across six sessions; this has 161 in one
build, because 372 of those rows had never been run and a plan nobody has time for tests nothing.

**How to use it.** Four lanes, in order. Each is self-contained and each ends somewhere sensible, so stopping
after any lane leaves a useful result rather than a half-finished one.

| Lane               | What it is                                                       | Time         | Run it when                           |
| ------------------ | ---------------------------------------------------------------- | ------------ | ------------------------------------- |
| **1 — Smoke**      | Does the mod work, and do the ten changes nobody has played yet  | ~25 min      | Every build                           |
| **2 — Backlog**    | The five features that shipped and have **never** been in a game | ~20 min each | Once, then only after touching them   |
| **3 — Regression** | What already passed once                                         | ~30 min      | Only if lane 1 turns up something odd |
| **4 — Round 4**    | The rebuild after the last results were banked — none of it has been in a game | ~30 min | This build. It is where the bugs are  |

**Lane 4 is the long one and it is fine to stop inside it.** It is split into three tables and each stands alone,
so appearance / cables / everything-else can be three sittings. If you only have time for one table, do
**cables** — it is the newest code and the only one that can split a network.

Write in **Result**: `OK`, or _what actually happened_. Leave it blank if you did not get to it — blank means
"not run", and that is a real and useful answer. **Do not write `cant check`**: if a row is blocked by an
earlier failure, write `blocked by <row>` so it comes back next round instead of being explained away.

★ marks a row that has **never been tested**. There are 164 of them out of 213 rows — rounds 4 and 5 both
added more than a sitting's worth, and lane 4 is where most of them are.

---

## Setup — one command, two minutes

1. Copy the folder `docs/dev/vstest/` into `<world>/datapacks/`, so you get
   `<world>/datapacks/vstest/pack.mcmeta`. It is already laid out as a datapack — do not rename or flatten
   anything. (Copying the _contents_ of `docs/dev/` was the old instruction and it never worked: a pack with
   no `data/` folder loads and does nothing.)
2. Creative, `/reload`, clear about a dozen inventory slots, then:

```
/function vstest:setup
/gamerule advance_time false
/gamerule advance_weather false
```

That hands you **eight chests, already stocked**. Place them wherever your base wants them — they are chest
items carrying their contents, so the chest you put down is already full.

| Chest                                   | What is in it                                                                                                                                                                                                             |
| --------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Vanilla Storage Kit** _(named, gold)_ | Every block and item this mod adds, one slot each                                                                                                                                                                         |
| **Test Support Kit** _(named, gold)_    | The vanilla side: 164 iron blocks — exactly a four-layer beacon — plus a beacon, bookshelves, enchanting table, anvil, grindstone, furnaces, dyes, hoppers, redstone, and a shulker box already holding bread and torches |
| **Six unnamed chests**                  | The test contents. **Place these six in a row, touching** — they become one cluster, and a Storage Link adopts all six at once                                                                                            |

The two kits are named so you can find them in a full inventory. The six content chests are deliberately
unnamed: they are just stuff, and naming them would imply they meant something.

What is in the six, and why:

- **Building blocks, eight kinds of log, ores and ingots, food and materials.** Enough variety that the
  search, sort and grouping rows have something to bite on. The ore chest already holds iron, which is what
  makes the top-up pass visible with no configuration. Bread and torches are what the Backpack Dock's stock
  list asks for.
- **Ten iron pickaxes at ten different wears.** Two salvage rows depend on the exact numbers: an iron pickaxe
  has 250 durability, so `damage 125` is the half-worn one the bench must **refuse**.
- **One of every case the Salvage Bench answers differently:** fresh, nearly-broken netherite, enchanted,
  renamed, curse-only, elytra, trident, totem, armour.

**No hand-crafting needed.** The damaged, enchanted and renamed tools the salvage rows want are already made.

**Third-party mods.** `gradlew runClient` now boots with whatever jars are in the project's `mods/` folder —
they are copied into the run folder first, so they load through the ordinary mod-folder path rather than off
the classpath. That is what makes lane 2E (Sophisticated) and the Jade rows runnable at all. Gametests and
datagen are deliberately left out of that, so neither depends on which mods happen to be installed.

**If the function will not load**, the eight `/give` lines are in `docs/dev/vstest/data/vstest/function/setup.mcfunction` and can be pasted
into chat one at a time instead — the file is plain commands with `#` comments.

**The three commands that answer everything:** `/vstorage graph`, `/vstorage index`,
`/vstorage cluster <link pos>`. When a row says "check the graph", that is what it means.

**Reading conventions.** _Actionbar_ is the line above the hotbar. _Cluster_ = containers touching face-to-face.
_Network_ = clusters + trims + hub + access blocks. A **restart** means quit to title and back — needed only in
lane 3's config block, which is why that block is last.

---

# Lane 1 — Smoke (~25 min)

Build the base and check the ten things that changed in the last round. If this lane is green, the mod works.

## 1A. Build it (one continuous build, ~6 min)

| #   | Do                                                                                                   | Expect                                                                                                              | Result                                                                          |
| --- | ---------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------- |
| 1   | Place a Network Hub. Run out a line of 6 Storage Trims from it                                       | Trims are full solid cubes. `/vstorage graph` shows one network, one hub                                            |                                                                                 |
| 2   | Put the six unnamed chests in a row, run the trims to them, place a Storage Link against any of them | Actionbar names what it adopted. `/vstorage cluster <link>` lists **all six** — they touch, so they are one cluster |                                                                                 |
| 3   | Put a Storage Terminal on the trim run and open it                                                   | Opens **already full** — the wall's contents, within a second or two. Never stuck on _"Reading the network"_        |                                                                                 |
| 4   | Put a lone chest somewhere on the cluster, drop cobble in it **by hand**, watch the terminal         | The count appears without you touching the terminal — this is the diff scan noticing an outside change              |                                                                                 |
| 5   | Sneak-scroll the hub, a trim and the terminal                                                        | Frame material cycles on each. Break one and it drops **the variant you set**, not oak                              |                                                                                 |
| 6   | Mine hub, trim, link and terminal with a pickaxe, then place them back                               | All drop themselves and break in about a second. By hand: slow, drops nothing                                       |                                                                                 |
| 7   | Right-click a trim with a dye, then with a plain block. Sneak-right-click it empty-handed            | Dyes; then wears the block as a facade; then gives the donor block back                                             | block fed update after a block update not instant, same with taking out a block |
| 8   | Hold the Tuner and look at the base                                                                  | Copper particles on wiring, yellow on facaded wiring, green around adopted containers                               | works good but how about an outline instead of particles with a VERY sligh hue  |
| 9   | Quit to title, reload, `/vstorage graph`                                                             | Identical. Nothing dissolved                                                                                        |                                                                                 |

## 1B. The two promises (~4 min) — these must never regress

| #   | Do                                                                                           | Expect                                                                                               | Result |
| --- | -------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------- | ------ |
| 10  | Fill every chest in the cluster to the brim with cobble, then deposit iron from the terminal | Refused. The iron **stays on your cursor**. Nothing is destroyed                                     |        |
| 11  | Same, but with your own inventory also full, and withdraw a stack                            | Whatever will not fit goes **back into the network**, not on the floor                               |        |
| 12  | `/vstorage index` on the base, then again with a terminal open and nothing moving            | Scan cost per tick well under 0.5 ms, and the second reading is not higher for the screen being open |        |
| 13  | Break the trim in the middle of the run, then put it back                                    | Network splits and rejoins. The terminal on the far side says _why_ it is empty                      |        |

## 1C. New this round — ten changes with zero play time

| #    | Do                                                                                   | Expect                                                                                                                    | Result                                         |
| ---- | ------------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------- |
| 14 ★ | Open the terminal, tick **keep hotbar** in the keep list, look at your hotbar slots  | Every hotbar slot holding something has an **amber corner mark**. Before this round only pinned items did                 |                                                |
| 15 ★ | Press Space (quick deposit) with keep hotbar on                                      | Nothing from the hotbar moves. The marks told the truth                                                                   |                                                |
| 16 ★ | Escape → Options → Controls, scroll for **Vanilla Storage**                          | A category with **Quick deposit**, bound to Space. **Not** flagged as conflicting with Jump                               | flagged as conflict but thats normal behaviour |
| 17 ★ | Rebind it to `G`, reopen the terminal, press `G`                                     | Quick deposit runs. Space no longer does it                                                                               |                                                |
| 18 ★ | Deposit a stack from the terminal into a chest cluster ~10 blocks away               | A short arc of **item particles** flies from the terminal to that cluster                                                 |                                                |
| 19 ★ | Press quick deposit with a full inventory spread across several clusters             | At most **3** trails, not one per stack. Judge whether it reads or is a mess — this is the row most likely to need tuning |                                                |
| 20 ★ | Type `@` in the search box, one character at a time toward `@minecraft`              | The grid **stays still**. It used to flash the whole network on the bare `@`. Same for `#`, `$`, `*`, `>`                 |                                                |
| 21 ★ | Place a Tool Link on the trim run with **no workstation beside it**, open a terminal | **No W button.** Before this round it appeared and opened an empty list                                                   |                                                |
| 22 ★ | Put a furnace beside that Tool Link, then **reopen** the terminal                    | W button is there. (It will not appear while the screen is already open — that is expected)                               |                                                |
| 23 ★ | Artisan Bench on the network, queue a big craft, reopen the planner on any item      | A **Cancel n** button left of Craft. One click cancels; the count goes to zero                                            |                                                |
| 24 ★ | Hub screen → Diagnostics, with a job running and a Resonator placed                  | Rows for **Crafting jobs** and **Wireless reach**. Neither existed before                                                 |                                                |
| 25 ★ | Same screen with no jobs and no wireless blocks                                      | Those two rows are **absent**, not showing zero                                                                           |                                                |

## 1D. The joining base coat (§8.6) ★ all new — ~6 min, no play time

Round 6's only feature. **Every row is looking at a texture**, so do them with the sun up and the blocks unpainted
unless a row says otherwise. These rows were written for the placeholder 1px border; the base coat is drawn now
(lane 1E), so a "join" looks like *the bevelled frame going away along that edge*, and row 218's "single corner
pixel" is now a small mitred turn of the frame, three pixels square. The rows themselves still hold.

| #     | Do                                                                                                    | Expect                                                                                                                        | Result |
| ----- | ----------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------- | ------ |
| 214 ★ | Place **one** Storage Trim on the ground, on its own, and look at it                                  | All four edges of every face have the border. Exactly as it looked before this round                                          |        |
| 215 ★ | Place a second trim beside it                                                                         | The border **disappears along the join** on both blocks. The outside of the pair still has its border all the way round       |        |
| 216 ★ | Extend to a straight run of five                                                                      | One continuous frame round the whole run. **No border lines inside it anywhere**                                              |        |
| 217 ★ | Build a solid 3×3 wall of trims                                                                       | The middle block has no border on the face you are looking at. The eight round it are framed only on the outside              |        |
| 218 ★ | Take the **middle** block of that 3×3 out                                                             | The hole is outlined. The four diagonal blocks each show a **single corner pixel** turning the frame round it                 |        |
| 219 ★ | Look at the same wall from the side and from above                                                     | Same behaviour on every face. In particular the **top** face of the run is framed as one strip, not per block                 |        |
| 220 ★ | Put a **Storage Terminal** in the middle of a trim wall                                                | Its frame joins the trims. Its screen overlay is **unchanged and still on its front** — the join must not move or hide it     |        |
| 221 ★ | Rotate that terminal to face each of the four directions (break and replace)                           | The join is correct in all four. **This is the row that catches a UV-rotation bug** — a wrong one shows a border on a joined edge, or a missing one on a lone edge |        |
| 222 ★ | Dye half of a straight run red, leave the rest undyed                                                  | The frame **breaks exactly at the colour change**: both halves are framed along that join                                     |        |
| 223 ★ | Dye the other half red too                                                                            | The frame closes up again into one run                                                                                        |        |
| 224 ★ | Dye one block blue in the middle of a red run                                                          | Frames on both sides of it, and round the blue block itself                                                                   |        |
| 225 ★ | Facade one block in the middle of a joined run with any vanilla block                                  | The facaded block draws the donor whole; its **neighbours close their frames against it**                                     |        |
| 226 ★ | Strip that facade off (§8.3)                                                                           | The run joins back up immediately, no relog                                                                                   |        |
| 227 ★ | Hide a face on a joined block with the Paint Brush's face screen                                       | The **overlay** goes; the joining frame stays exactly as it was. Hiding a decoration may not revert the frame                 |        |
| 228 ★ | Build a run that **crosses a chunk boundary** (F3 for the border), then break a block on one side      | Both sides update. A stale join line on the far side of the seam is the bug this row exists for                                |        |
| 229 ★ | Place a **cable** (any) beside a joined trim run                                                       | The cable is untouched — core and arms, no join line — and the trim beside it **keeps** its border on that face               |        |
| 230 ★ | Place a **Storage Monitor** flat against a joined trim wall                                            | Same: the monitor is unaffected and the trim behind/beside it stays framed towards it                                         |        |
| 231 ★ | Place an **Armory Rack** and a **Backpack Dock** beside a joined run                                   | Neither joins. Both keep their own frame, and the run frames itself against them                                              |        |
| 232 ★ | Look at any trim in your **hand, hotbar and the JEI list**                                             | The item icon is the **lone block** picture, all four edges framed, whatever the world looks like                             |        |
| 233 ★ | Break a joined block and watch the particles                                                           | Particles look like the base coat, same as before. Nothing missing-texture purple                                             |        |
| 234 ★ | Save and quit to title, reload the world, look at the same wall                                        | Identical. Joins are derived from blockstates, so a reload must change nothing                                                |        |
| 235 ★ | Build a 10×10 wall of trims and watch F3's frame time while placing the last few                       | No stutter beyond what placing any block costs. **This is the §10 row** — a wall must not get slower as it grows              |        |
| 236 ★ | Turn `colorSegregation` **on** in the config, restart, look at a mixed-dye run                         | The frame still breaks at the colour change, and now the network does too (`/vstorage graph` shows two networks)              |        |

## 1E. The drawn textures (docs/TEXTURES.md §6) ★ all new — ~8 min, no play time

Every texture in the mod was redrawn by the scripts in `tools/`, and **undyed is now copper**. None of it has been
in a game. `docs/texture-preview.png` is what it should look like; say where the game disagrees with it.

| #     | Do                                                                                                    | Expect                                                                                                                        | Result |
| ----- | ----------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------- | ------ |
| 237 ★ | Place one undyed Storage Trim in daylight                                                              | A **copper** panel: a raised lip lit from the top-left, a thin groove, a brushed field. Not grey, not magenta                 |        |
| 238 ★ | Build a 5×5 wall of undyed trims and stand ten blocks back                                             | One brushed copper surface. **No dark diagonal stripe repeating every block**, and no line anywhere inside the wall           |        |
| 239 ★ | Take the middle out of that wall                                                                       | The hole is framed, and each of its four inside corners is a clean mitred turn — **no notch, no spur, no stray pixel**        |        |
| 240 ★ | Dye four trims apart from each other: white, blue, lime, black                                         | White is pale steel and clearly **not** the undyed copper. Blue and lime are clean colours, not muddy. Black is dark but still shows its frame |        |
| 241 ★ | Look at a trim, a terminal and a hub in your hotbar and in JEI                                         | **Copper**, like the placed blocks. A grey icon means the item tint did not load                                              |        |
| 242 ★ | Place an Armory Rack and a Backpack Dock                                                               | Copper frames like everything else. **A grey rack or dock is the bug this row exists for**                                    |        |
| 243 ★ | Put a Terminal, Crafting Terminal, Artisan Bench and Salvage Bench in a wall; look from 8 blocks        | Iron screen with a cyan list / oak screen with an amber grid / iron cog / grindstone with sparks. Say which pair you confuse, if any |        |
| 244 ★ | Import, Export and Stock Node side by side; look from the front and from directly above                | Green arrows pointing in / amber pointing out / blue pointing out with a half-filled mouth. Readable from every side          |        |
| 245 ★ | Place a Link Cable, a Tool Cable and an Import Cable                                                   | The core shows the middle of the marking — an amethyst eye, a brass pin, a green mouth — not a cut-off fragment               |        |
| 246 ★ | Look at a Storage Monitor that has an item assigned                                                    | The screen is solid (no see-through pixels) and the count and item read cleanly over it                                       |        |
| 247 ★ | Put a Wireless Terminal and a Wireless Crafting Terminal side by side in the hotbar                    | Told apart at a glance: iron and cyan against oak and amber                                                                   |        |
| 248 ★ | Scroll the mod's items in JEI                                                                          | Nothing missing-texture. The five crafting upgrades read as one family with different pictures                                 |        |
| 249 ★ | Break a trim and watch the particles                                                                   | Copper-coloured, like the block. Grey particles are worth writing down but are not a blocker                                  |        |

---

# Lane 2 — The backlog

Five features that shipped and were never played. Do them in any order; each is independent. **These are where
the bugs are**, simply because nothing has looked yet.

## 2A. Salvage Bench (~20 min, 79 rows compressed to 16) ★ all new

| #     | Do                                                                                                      | Expect                                                                                                                                             | Result                                                                                                                                                                                                       |
| ----- | ------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| 26 ★  | Place a Salvage Bench on the trim run, open it                                                          | Three panes: candidates, queue, yield. `/vstorage graph` counts it as an access block                                                              | the icons are offset a lot also item names are nonexistent, they are next to the inventory, and the candidates count overlays the salvage uncraft auto row, all items that arent netherite show as no recipe |
| 27 ★  | Open the bench and look at the candidates pane (one of the six already holds ten pickaxes at ten wears) | All listed, **worst durability first**, with matching durability bars                                                                              | no full durability listed and they should be                                                                                                                                                                 |
| 28 ★  | Hold a damaged tool in your own inventory                                                               | Listed too, marked _"on you"_ rather than _"in network"_                                                                                           |                                                                                                                                                                                                              |
| 29 ★  | Left-click a candidate, then right-click one                                                            | Left queues 1; right queues up to 64. Middle pane shows the exact yield                                                                            |                                                                                                                                                                                                              |
| 30 ★  | Queue a **fresh iron pickaxe**                                                                          | `1 iron ingot, 1 stick`                                                                                                                            |                                                                                                                                                                                                              |
| 31 ★  | Queue a **half-worn iron pickaxe**                                                                      | Refused: _"Too worn to return anything"_                                                                                                           | there should be no case as such                                                                                                                                                                              |
| 32 ★  | Queue a fresh **netherite** pickaxe, then a nearly-broken one                                           | Both give **1 netherite ingot**, in a different colour. Tier material is never scaled                                                              |                                                                                                                                                                                                              |
| 33 ★  | Queue the enchanted pickaxe, the renamed one, the elytra, and the totem                                 | Three different refusals — _Enchanted_, _Named_, _Cannot be salvaged_. The totem is **not listed at all**: no durability, so it is not a candidate |                                                                                                                                                                                                              |
| 33a ★ | Queue the **curse-only** pickaxe (Vanishing Curse, damaged)                                             | **Accepted.** A grindstone cannot strip a curse, so refusing it would be impossible advice — add a real enchantment and it is refused again        |                                                                                                                                                                                                              |
| 34 ★  | Queue several enchanted tools at once                                                                   | _"N skipped: Enchanted…"_ as **one** line, not N lines                                                                                             |                                                                                                                                                                                                              |
| 35 ★  | Press **Salvage** once                                                                                  | Label becomes _"Click again to confirm"_. Check `/vstorage index` — **nothing consumed yet**                                                       |                                                                                                                                                                                                              |
| 36 ★  | Add a row, look at the button                                                                           | Back to _"Salvage"_. An edit takes the confirmation away                                                                                           |                                                                                                                                                                                                              |
| 37 ★  | Press it twice                                                                                          | Queue runs, items gone, yields in the network                                                                                                      |                                                                                                                                                                                                              |
| 38 ★  | Fill the network completely, then salvage                                                               | Yields go to **your inventory**. Nothing destroyed                                                                                                 |                                                                                                                                                                                                              |
| 39 ★  | Close the screen with a queue in it, reopen                                                             | Queue is empty and nothing was consumed                                                                                                            |                                                                                                                                                                                                              |
| 40 ★  | Switch to the **Uncraft** tab, queue a netherite pickaxe, run it                                        | A diamond pickaxe **and** a netherite ingot. Queue the diamond one: _"Nothing to step down to"_                                                    |                                                                                                                                                                                                              |
| 41 ★  | Craft an iron pickaxe from network stock, then salvage it fresh                                         | You are **down** at least one ingot. This is §4.14's whole promise — never level, never up                                                         |                                                                                                                                                                                                              |

## 2B. Tool Links and remote workstations (~15 min, 59 rows → 12) ★ all new

| #    | Do                                                                                                                      | Expect                                                                           | Result                                           |
| ---- | ----------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------- | ------------------------------------------------ |
| 42 ★ | Tool Link touching a furnace, right-click it                                                                            | _"Linked to Furnace at x, y, z"_                                                 |                                                  |
| 43 ★ | Tool Link touching only trims, right-click                                                                              | _"Nothing linkable beside this — a workstation has to have a screen"_            |                                                  |
| 44 ★ | Tool Link against a **Storage Terminal**                                                                                | Refused — our own network blocks are never stations                              |                                                  |
| 45 ★ | Press **W** on a terminal                                                                                               | Panel lists one row per Tool Link with icon, name and coordinates                |                                                  |
| 46 ★ | Click the furnace row, put something in, walk to the real furnace                                                       | The item is really in that furnace                                               | enchanting table doesnt work anvil too           |
| 47 ★ | Link an **anvil** and an **enchanting table** (with bookshelves), open both remotely                                    | Anvil costs levels as in person; enchanting offers are what the bookshelves earn |                                                  |
| 48 ★ | Click a row for a station more than 64 blocks away                                                                      | _"— too far from here"_, and the click does nothing                              |                                                  |
| 49 ★ | Open a station remotely, then walk beyond 64 blocks from it                                                             | Screen closes itself                                                             |                                                  |
| 50 ★ | Open a linked **grindstone** remotely and disenchant something                                                          | A **Claim XP** button above the panel. No orbs reach you; its number goes up     | xp drops on the floor and appears in every block |
| 51 ★ | Press it, then reload the world and check again                                                                         | XP arrives; button reads 0. Banked XP **survives a reload**                      |                                                  |
| 52 ★ | Break a Tool Link with XP banked on it                                                                                  | Orbs pop out where the block stood, worth what was banked                        |                                                  |
| 53 ★ | Write a Config Card at an Import Node filtered to coal + raw iron, right-click the Tool Link with it, stock the network | The furnace gets fed and ingots come back. Terminal counts move both ways        | doesnt pull items                                |

## 2C. Wireless (~15 min, 75 rows → 12) ★ all new

| #    | Do                                                                                | Expect                                                                                     | Result                                       |
| ---- | --------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------ | -------------------------------------------- |
| 54 ★ | Right-click the ground with an unlinked Wireless Terminal                         | _"Not linked — right-click a Network Hub with this first."_                                |                                              |
| 55 ★ | Right-click your hub with it, then use it with **no Resonator** on the network    | Links. Then: _"This network has no wireless range — place a Resonator on it."_             |                                              |
| 56 ★ | Place a Resonator on the network, stand beside it, use the terminal               | Opens. _"Connected through a Resonator."_ Withdraw and deposit work as at a wall terminal  |                                              |
| 57 ★ | Walk to ~30 blocks, then ~40 blocks                                               | 30 opens; 40 says _"Out of range — walk closer to a Resonator, or build a Beacon Uplink."_ |                                              |
| 58 ★ | Open it in range, then walk out of range **with the screen open**                 | Screen closes itself rather than continuing to work                                        |                                              |
| 59 ★ | Place a Beacon Uplink, no beacon anywhere, right-click it                         | _"No lit four-layer beacon within 16 blocks."_                                             |                                              |
| 60 ★ | Build a full four-layer beacon within 16 blocks, wait ~5s, right-click the uplink | _"Beacon found… reachable dimension-wide."_                                                |                                              |
| 61 ★ | Remove the Resonator, use the terminal 500 blocks away in the same dimension      | Opens. _"Connected through the Beacon Uplink."_                                            |                                              |
| 62 ★ | Take one block out of the beacon's base (or roof it over), wait ~5s               | Uplink reports offline; terminal says _"Uplink offline — beacon obstructed."_              |                                              |
| 63 ★ | With the uplink working, go to the **Nether** and use the terminal                | Refuses — whole-dimension range stops at the dimension                                     |                                              |
| 64 ★ | Add an **Echo Anchor** to the network, go to the Nether, use it                   | Opens, shows the Overworld network. Withdraw there and `/vstorage index` agrees            | opens no items shown though and cant deposit |
| 65 ★ | Break the beacon while you are in the Nether, wait ~5s, use it again              | Refuses. The anchor **raises** the uplink's reach, it does not replace it                  |                                              |

## 2D. Backpack Dock (~10 min, 37 rows → 9) ★ all new

| #    | Do                                                                                                                             | Expect                                                                                           | Result |
| ---- | ------------------------------------------------------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------ | ------ |
| 66 ★ | Place a dock against a chest a Storage Link has adopted. Right-click it with an **empty shulker box**                          | _"Docked Shulker Box"_; one box leaves your hand                                                 |        |
| 67 ★ | Right-click again with a second box                                                                                            | _"Something is already docked here…"_. Nothing consumed                                          |        |
| 68 ★ | Right-click with a **cobblestone stack**, then with a **bundle**                                                               | Cobble does nothing; the bundle docks. The rule is "carries an inventory"                        |        |
| 69 ★ | Sneak-right-click empty-handed with your inventory **full**                                                                    | The pack drops on the floor rather than vanishing                                                |        |
| 70 ★ | Dock a box with 20 bread in it, open the terminal                                                                              | The 20 bread are listed with everything else                                                     |        |
| 71 ★ | Deposit 64 cobble while the cluster's chests have room                                                                         | Lands in the **chests**, not the pack — a dock is −20 insert                                     |        |
| 72 ★ | Fill every chest, deposit again                                                                                                | Now it goes in the pack. −20 is a low priority, not a refusal                                    |        |
| 73 ★ | Dock a box with items, **reload the world**                                                                                    | Still docked, still holding the same items. _This is the row that catches missing serialization_ |        |
| 74 ★ | Write a Config Card at an Export Node filtered to torches + bread, right-click the dock with it, then right-click empty-handed | _"Stocked n item(s) from the network"_; the pack holds them                                      |        |

## 2E. Sophisticated backpack strip (~10 min) ★ all new — **skip if Sophisticated is not installed**

| #    | Do                                                                  | Expect                                                                                   | Result                                                                                                                    |
| ---- | ------------------------------------------------------------------- | ---------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------- |
| 75 ★ | Craft a **Backpack Terminal Upgrade**, right-click your hub with it | _"Linked to the hub at x, y, z"_. The hub screen does **not** open                       |                                                                                                                           |
| 76 ★ | Slot it into a backpack, open the backpack                          | A tab on the **right** edge with the upgrade's icon                                      | cant slot in both with shift click and dragging it in (clone sophisticated backpacks and sophisticated core repos to fix) |
| 77 ★ | Click the tab                                                       | Panel flies out: search box, item column with counts, three buttons                      |                                                                                                                           |
| 78 ★ | Withdraw an item, then deposit one                                  | Both work against the real network; check the terminal agrees                            |                                                                                                                           |
| 79 ★ | Press quick deposit in the strip                                    | Everything goes **except** what the backpack's own memory slots claim                    |                                                                                                                           |
| 80 ★ | Shift + that button                                                 | Empties your **player** inventory instead, keep list respected                           |                                                                                                                           |
| 81 ★ | Withdraw past an item reserve                                       | Refused with an actionbar sentence. Clicking the same row again carries the confirmation |                                                                                                                           |
| 82 ★ | Walk out of wireless range with the strip open                      | It says why, rather than going blank                                                     |                                                                                                                           |

---

# Lane 3 — Regression

Everything here passed at least once. Run it if lane 1 was odd, or before a release.

## 3A. Terminal (§7)

| #   | Do                                                                                         | Expect                                                                                    | Result                                          |
| --- | ------------------------------------------------------------------------------------------ | ----------------------------------------------------------------------------------------- | ----------------------------------------------- |
| 83  | Search `iron`, `@minecraft`, `#logs`, `!cobble`, `>32`, and two terms at once              | Each filters correctly; terms AND together                                                |                                                 |
| 84  | Put ten damaged tools of mixed wear in the network                                         | They collapse into **one row** with a corner marker. Click it and the pile opens in place |                                                 |
| 85  | Cycle the sort: Name / Count / Mod / Recently added / Durability, and the direction toggle | All five sort, direction flips, and the choice survives closing the screen                | recently added doesnt work but its also unneded |
| 86  | Click a cell, right-click, middle-click, shift-click                                       | Stack / half / max stack / straight to inventory                                          | there is no way to take 1 item                  |
| 87  | Drag the grip under the scrollbar to resize                                                | Grid resizes, the menu reopens, your **search text and sort survive** the reopen          |                                                 |
| 88  | Reopen at a different terminal, then as a second player                                    | Your size follows you; the other player has their own                                     |                                                 |
| 89  | Right-click one of your own inventory slots                                                | Pins that item. Amber corner appears. Quick deposit skips it                              |                                                 |
| 90  | Set a reserve in the Hub, then withdraw past it                                            | Confirmation dialog with the real numbers. Confirm and it goes through                    |                                                 |
| 91  | Open a terminal on a hubless network, and on one with two hubs                             | Both **open** and explain themselves on screen                                            |                                                 |
| 92  | Crafting Terminal: use the 3×3, then press Clear                                           | Crafts normally; Clear empties the grid back into the network                             |                                                 |
| 93  | JEI installed: type in JEI's search, then in the terminal's                                | The two stay in sync both ways                                                            |                                                 |
| 161 ★ | **On a world that has never opened a terminal** (or after `/data remove entity @s ...` — easier: a fresh player), open a Storage Terminal | **Eight rows** of grid, not five. On a small window or a large GUI scale it opens **shorter** instead, and the resize grip is still on screen |        |
| 162 ★ | Drag the grip out to 12 rows, then set GUI scale to the largest your window allows and reopen | The terminal opens **as tall as fits** rather than off the edges. It does not grow back when you set the scale down again — drag it |        |
| 163 ★ | Crafting Terminal, same fresh-player conditions                                            | Shorter than the plain terminal by exactly the 3×3 block; on a 1080p window at the scale Minecraft picks it is about **four rows** |        |
| 164 ★ | Hub → **Filter** tab, press the **N** button beside the entry box                            | A dropdown drops under the box listing what the network holds, most-held first, with counts. Clicking a row adds it to the filter and the dropdown **stays open** |        |
| 165 ★ | With it open, type `iron`, then `@minecraft`, then `#logs` in that same box                 | The list narrows on each keystroke with **no lag and no packet**. The same syntax the terminal takes |        |
| 166 ★ | Type something that matches nothing, e.g. `zzz`                                             | "Nothing on this network matches that" — **not** an empty box, and not "not on a network" |        |
| 167 ★ | Press **Esc** with the dropdown open, then again                                            | First Esc closes the dropdown only; second closes the screen |        |
| 168 ★ | Hub → **Reserves** tab, same button                                                         | Same dropdown under that tab's box; a clicked row is added with a **one-stack** floor, which the steppers then change |        |
| 169 ★ | An automation node's filter, and the Salvage Bench's **Automation** tab (its filter column)  | Both have the button and the dropdown. The node's is shorter — four rows — which is expected, not clipping |        |
| 170 ★ | Unload the chunk of one cluster (walk away, come back into range of the hub only), then open the picker | Rows whose items are partly in that cluster say **"n unreachable"** in amber beside the name |        |
| 171 ★ | Open the picker on a hubless network                                                        | "This block is not on a network" — distinct from the no-match line in row 166 |        |
| 172 ★ | Open a Storage Terminal and look at the whole screen                                        | **Four separate frames**: an icon rail down the left, the mod's card, the scrollbar's card with workstation tiles under it, and the inventory as its **own card** ending after nine slots |        |
| 173 ★ | Drag the grip — now at the **mod card's bottom-right corner** — out and back              | Resizes as before; the inventory card **stays nine wide** at every grid size |        |
| 174 ★ | Press each of the five rail tiles: ?, sort, craft, W, ▲                                    | Manual / sort cycles (shift reverses) / craft mode / Workstations / your inventory is deposited. The W tile is absent with no Tool Link on the network |        |
| 175 ★ | Hover the sort tile                                                                          | Tooltip names the current sort **and** the shift gesture. The tile itself is a letter and an arrow |        |
| 176 ★ | With four or more Tool Links with workstations beside them, look right of the scrollbar      | Up to **four tiles**, each the station's own block icon. Clicking one opens it. An empty or unloaded link gets **no** tile — the W list explains those |        |
| 177 ★ | Look at the line under the grid, then type in the search box                                 | "n of m item types", and a **filtered** chip appears. An unreachable chunk adds an amber **unreachable** chip; a bench on the network adds **bench found** |        |
| 178 ★ | The keep-list letters H / O / A                                                              | They are in the **Inventory card's header row** now, not in the network panel's corner. They still work and still mark slots |        |
| 179 ★ | Crafting Terminal: lay out a recipe with one item per slot, press **↓** (Refill)          | Every occupied slot fills to a **full stack** from the network. Empty slots stay empty. Then shift-craft and it runs many times |        |
| 180 ★ | Same screen: the 3×3's header, well, arrow and result                                    | A **Crafting** header over its own well, a long arrow, then the result. Clear (**x**) still empties it into the network |        |
| 181 ★ | Open the planner (craft mode + click an item) and the Workstations list                      | Both still open centred over the screen and still take every click while they are up |        |
| 182 ★ | Open the Hub and look at the bottom of the screen                                            | The player's inventory is its **own card**, ending after nine slots — not a strip in a 320-wide panel |        |
| 183 ★ | Priority tab with four or more clusters                                                      | Every row is **two lines**: name (and its group) on top, "n containers · m types · used / total slots" underneath, fill bar and % stacked at the right |        |
| 184 ★ | Drag a row to reorder, and use the − / + steppers                                        | Both still hit the row you aimed at — the rows are taller than they were |        |
| 185 ★ | Diagnostics tab                                                                              | Opens with **three figures and bars** (scan cost, last scanning tick, rebuilds/min), then the table. The scan bar is measured against 0.5 ms |        |
| 186 ★ | Armory Rack: put a few tools in, look at the header and the line under the slots              | "n / 54 slots" in the header, and a line saying it takes gear only. Its inventory is its own card |        |
| 187 ★ | Artisan Bench with no upgrades, then with each upgrade in turn                               | Four rows of **chip + sentence** in a well. The chip changes (Off/On, ×1/×4, 20t/5t) and the sentence still explains it |        |
| 188 ★ | Queue a big craft from a terminal, then open the bench                                       | The line under the effects says **n jobs running**. With nothing queued it says none |        |
| 189 ★ | Config Card: right-click in the air with one slot written and one blank                      | Each slot shows entries and redstone mode under its number; the well under the grid describes whichever slot the mouse is over |        |
| 190 ★ | Stock Node with three items in its list                                                      | Each row has its own **− n +**. Nudge one: only that row changes, and the number goes bright once it differs from the header's |        |
| 191 ★ | Same node: set row 2 to 16, then break and replace the node with a Config Card written from it | The per-row amounts come back. A card written **before** this round writes every row on the single amount |        |
| 192 ★ | Watch a Stock Node with rows at different amounts actually run                                | Each row settles at its own number, not all at the header's |        |
| 193 ★ | Any node's title row                                                                          | "8 items every 0.4s", matching the server's `nodeBatch` / `nodeInterval`. Change them in the config and reopen |        |
| 194 ★ | Press **?** on any screen                                                                    | The manual opens **two-pane**: chapter list on the left, page on the right, at the chapter for that screen. The footer says which screen you came from |        |
| 195 ★ | Click three different chapters in the list, then use **<** and **>**                          | The list jumps straight to a chapter; the arrows still turn pages within one and roll into the next |        |
| 196 ★ | Salvage Bench: queue an enchanted tool and a tool that holds items                            | Each refused row's second line is **red**, not amber. The summary beside the button is red too, except the offline notice which stays amber |        |
| 197 ★ | Open any terminal and look left of the player's inventory                                    | A narrow card under the icon rail with **five slots**: helmet, chestplate, leggings, boots and a shield outline. No header on it |        |
| 198 ★ | Drag a chestplate from the grid into that card, and drag the worn one out                    | It equips and unequips — the sound plays and it appears on your body. Boots refuse the helmet slot |        |
| 199 ★ | Shift-click a worn helmet in that card, then turn the keep letter **A** on and press quick deposit | Shift-click deposits it to the network like any other slot. With **A** on, quick deposit leaves all five alone and they carry the amber corner |        |
| 200 ★ | Resize the grid to 3 rows and to 12, and open a Crafting Terminal                            | The equipment card stays beside the inventory card at every size, and never hangs below it. Row 161's row counts are **unchanged** by it |        |

## 3B. Hub screen (§6)

| #   | Do                                                                            | Expect                                                                                              | Result                       |
| --- | ----------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------- | ---------------------------- |
| 94  | Tab 1 Map                                                                     | Drawn from real world coordinates. Click a node to inspect it                                       |                              |
| 95  | Tab 2 Priority: drag a row up the ladder                                      | Numbers rewrite themselves in steps of five. Unedited rows draw dimmer than edited ones             | no increase decrease buttons |
| 96  | Shift-select several rows, set mode for all of them                           | All change together                                                                                 |                              |
| 97  | Tab 3 Flow: drop an item in                                                   | Names the winning cluster and **why** ("top-up pass, priority 20"). Reverse mode answers extraction |                              |
| 98  | Tab 4 Reserves: add one by search                                             | Shows the floor beside what is actually held                                                        | there is no add by search    |
| 99  | Tab 5 Groups: make one, assign clusters, then delete it                       | Delete **releases** its members rather than leaving them pointing at nothing                        | cant unnasign                |
| 100 | Tab 6 Cluster: toggle sticky, capacity guard, extract strategy, void overflow | All four apply. Void overflow **arms and asks for a second click**, and disarms itself after ~2s    |                              |
| 101 | Press `?` on every screen                                                     | Opens the manual at the relevant page                                                               | opens last page              |

## 3C. Routing (§5)

| #   | Do                                                              | Expect                                                                                      | Result                                                                                                  |
| --- | --------------------------------------------------------------- | ------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------- |
| 102 | Two clusters, one already holding iron. Deposit iron            | Goes to the one that already has it — the top-up pass, with no configuration                |                                                                                                         |
| 103 | Set one cluster to insert priority 40, deposit again            | Priority wins over the top-up pass                                                          | shouldnt top up is topup, topup in combination with priority if 2 different clusters have the same item |
| 104 | Set a cluster to **sticky**, deposit something it does not hold | Refused by that cluster; another takes it                                                   |                                                                                                         |
| 105 | Set a **capacity guard** of 3, fill the cluster                 | Three slots stay empty                                                                      |                                                                                                         |
| 106 | Set a cluster to Extract-only, then Read-only                   | Extract-only refuses deposits; read-only is listed but never touched                        |                                                                                                         |
| 107 | Put a **furnace** in a cluster with fuel and ore in it          | Contents are listed; routing **never** takes them                                           |                                                                                                         |
| 108 | Mark a cluster Void Overflow, fill the network, deposit         | Overflow is destroyed — the only such path in the mod, and only because you ticked it twice |                                                                                                         |

## 3D. Automation, monitors, racks (§4.7, §4.8, §4.13)

| #   | Do                                                                             | Expect                                                                                                 | Result                                                                                                                                                                                              |
| --- | ------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------------ | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 109 | Import Node against a chest of cobble, on the network                          | Cobble flows into the network at a fixed rate                                                          |                                                                                                                                                                                                     |
| 110 | Export Node into an empty chest, filtered to iron                              | Iron flows out. Empty the network and it stops without breaking                                        |                                                                                                                                                                                                     |
| 111 | Stock Node targeting 64 coal in a furnace                                      | Tops up to 64 and **stops**. Take some out and it refills. Put 100 in and it does not drain the excess | works but make it better by allowing to input into the top slot also, better menu for that                                                                                                          |
| 112 | Set a node's redstone mode to _while powered_ then _one per pulse_             | Both obey. A pulse moves exactly one operation                                                         |                                                                                                                                                                                                     |
| 113 | Config Card: write at one node, read at another                                | Settings copy across                                                                                   |                                                                                                                                                                                                     |
| 114 | Storage Monitor: sneak-right-click with an item, then left- and right-click it | Assigns; left withdraws a stack, right deposits. Count drawn on the block face                         | if has no item it should be a simple right click without sneak, its more intuitive then shift right click to change, also inputting tries placeing and eats one item before a block update in front |
| 115 | Armory Rack: try a stack of cobble, then a sword, then a shulker box           | Only max-stack-1 non-containers go in. 54 slots                                                        |                                                                                                                                                                                                     |
| 116 | Break a full Armory Rack                                                       | Contents spill; the rack does not pocket them                                                          |                                                                                                                                                                                                     |

## 4A. Round 4's rebuild — appearance, cables, and everything else with no play time ★ all new

Nothing in this section has ever been in a game. It is the whole of what the round built after the test results
were banked: one base coat and a role overlay per block (§8.1), the Paint Brush (§8.3), cables (§4.16), the
Backpack Dock's bracket, the Config Card's four slots, the Wireless Crafting Terminal, and the JEI work.

**Craft a Paint Brush first** — stick + copper ingot + any wool — because half of these rows need one, and it is
the item most likely to be missing from a creative bar you have already set up.

### Appearance (§8.1, §8.3)

| #     | Do                                                                                                | Expect                                                                                                                    | Result |
| ----- | ------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------- | ------ |
| 119 ★ | Look at a wall with a Terminal, a Crafting Terminal, an Artisan Bench and a Salvage Bench in it    | All four share one frame and are told apart **only** by the marking on their front. Say plainly whether that reads or not  |        |
| 120 ★ | Look at the same wall from 8 blocks, then 20                                                       | Still four different blocks at 8. Say where it stops working                                                              |        |
| 121 ★ | Hold a Terminal, a Hub, a Cable and an Import Node in your hotbar                                  | Four different icons. The Terminal's icon shows its **front**, not a screen on every side                                  |        |
| 122 ★ | Paint Brush with the wheel on **Recolour**, dye in the other hand, right-click a trim; then a Hub; then a Terminal | All three take the dye. **The frame colours and the marking does not** — that is the whole point of the split              |        |
| 123 ★ | Right-click a trim with a **dye in hand and no brush**                                             | Nothing happens. Every appearance change needs the brush now, and a Hub clicked with planks **opens** instead of painting  |        |
| 124 ★ | Brush with the wheel on **Wear a block**, oak planks in the other hand, right-click a Storage Terminal's front | Wears oak planks — **and keeps its screen.** A camouflaged terminal must still be usable                                   |        |
| 125 ★ | Sneak-right-click that terminal with the brush                                                     | Facade strips, the plank comes back                                                                                       |        |
| 126 ★ | Brush with the wheel on **Faces**, right-click a Storage Link, turn **Top** off in the screen, then on again | The marking on that face disappears, then comes back. The block stays a solid cube either way |        |
| 127 ★ | Hide a face, then **reload the world**                                                             | Still hidden. Hide it, put it back, reload — nothing saved, nothing left behind                                            |        |
| 128 ★ | Hold a chest and try to facade a trim with it (brush in hand)                                       | Refused with a message. A chest is not a picture and must never be eaten to paint a wall                                   |        |
| 129 ★ | Break a facaded trim                                                                               | Trim and donor both drop                                                                                                  |        |
| 130 ★ | Hold the Tuner near facaded wiring                                                                 | Yellow outline on the facaded blocks, copper on the plain ones — unchanged from last round, checked because §8 moved       |        |
| 131 ★ | Place a Storage Monitor on a wall with a solid block **directly in front of where you stand**       | The screen is still drawn. It used to be culled by that block — the cullface was on the wrong quad                          |        |
| 201 ★ | Hold the Paint Brush and **sneak-scroll** three times                                               | The actionbar names *Wear a block* → *Recolour* → *Faces* and wraps. The brush's tooltip says the same thing. Scroll back and it goes the other way |        |
| 202 ★ | Hold a **Config Card** and sneak-scroll                                                             | Its active slot still cycles. This stopped working two rounds ago when the whole listener was deleted with §8.2's frame materials — check it, do not assume |        |
| 203 ★ | Hold a pickaxe, or nothing, and sneak-scroll                                                        | Your **hotbar selection** changes as normal. The mod only swallows the wheel when it actually used it |        |
| 204 ★ | Wheel on **Recolour**, oak planks in the other hand, right-click a trim; then swap the hands' contents | Both refuse with a sentence naming what the mode wanted. **Nothing is spent** either time |        |
| 205 ★ | Wheel on **Faces**, right-click a Storage Link                                                      | A screen opens: a net of the cube with Top / Bottom / North / East / West around it and **South on its own row**, "n of 6 showing", and what the block is wearing |        |
| 206 ★ | Turn two faces off, press **Done**, walk round the block                                            | Those two markings are gone and the block is still a solid cube. Reopen the screen and it says the same thing |        |
| 207 ★ | With face edits made, **reload the world**                                                          | Still as you left it. Put every face back the way it started and reload again — nothing saved, nothing left behind |        |
| 208 ★ | Build a run of eight trims, edit one's faces, then **Copy faces onto → Everything touching**        | All eight take them. The actionbar says how many changed. A trim not touching the run is untouched |        |
| 209 ★ | On a real network, **Copy faces onto → Everything on this network**, then **Undo last copy**        | Every block of that kind changes, and the undo puts them all back. Press Undo again: "Nothing to undo" |        |
| 210 ★ | **Copy faces onto → The next block I click**, then click another block of that kind; repeat and click a **different** kind | The screen closes and the brush's tooltip says it is armed. The first click pastes and disarms. The second refuses, says why, and disarms anyway |        |
| 211 ★ | On a block that is facaded, dyed **and** face-edited, press **Strip everything**                    | All three come off in one press and the donor block is handed back. It is **not** undoable, which is why the donor comes back |        |
| 212 ★ | Open the face screen on a block that is not on a network and press the network copy                 | "This block is not on a network" — not silence, and not a copy of nothing |        |
| 213 ★ | Leave the face screen open and have the block broken underneath it (second player, or /setblock)     | The screen closes itself rather than sending edits about a block that is gone |        |

### Cables (§4.16)

| #     | Do                                                                                                        | Expect                                                                                                                        | Result |
| ----- | --------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------- | ------ |
| 132 ★ | Craft a Cable from a Storage Trim, and a Trim back from a Cable                                            | Both work, one for one, both ways                                                                                              |        |
| 133 ★ | Run 6 Cables from a Hub, then a Trim on the end, then `/vstorage graph`                                    | One network. Cables and trims mix freely; the run reads as a line, not a row of blocks                                         |        |
| 134 ★ | Look at a cable with neighbours on some sides and not others                                               | Arms only where something is. Walk into the gaps — **you cannot**, the collision matches what is drawn                         |        |
| 135 ★ | Put a Link Cable against a chest wall                                                                      | It adopts the whole cluster like the block form, and an arm points at the chests                                               |        |
| 136 ★ | Tuner: right-click the **side** of one cable in the middle of the run, aiming at the arm                    | That arm vanishes, on both cables. `/vstorage graph` shows **two** networks; the far half's terminal says it has no hub         |        |
| 137 ★ | Right-click the **same side of the same cable** again                                                      | Restored. One network again. This is the only way back — there is no restore-all-six, on purpose                                |        |
| 138 ★ | Cut a face, then **reload the world**                                                                      | Still cut, still two networks                                                                                                  |        |
| 139 ★ | Cut a face, then break that cable and place a new one there                                                | The new cable is **whole**. Cuts go with the block they were on                                                                |        |
| 140 ★ | Left-click a cable with the Tuner; then with your hand; then with a pickaxe                                | Tuner: gone in one swing, and it drops. Hand: slow, drops nothing. Pickaxe: normal                                             |        |
| 141 ★ | Facade a cable with oak planks                                                                             | Draws as a **whole oak block** — no arms, no marking — and you cannot walk through it. A cable you hid is hidden                |        |
| 142 ★ | Dye a run of cables                                                                                        | A coloured line. This is the form the dye reads best on                                                                        |        |
| 143 ★ | Place an Import Cable facing a chest, set a filter, and let it run                                          | Identical to an Import Node: same filter screen, same rate, same redstone modes                                                |        |
| 144 ★ | Config Card: write at an Import **Node**, read at an Import **Cable**                                       | Copies across. They are one block class, so a card must not care which form it was written at                                   |        |
| 145 ★ | Place an Import Cable, then **reload**, then check it still pulls                                            | Still configured. This is the row that catches a missing block entity                                                          |        |
| 146 ★ | Set `colorSegregation = true`, dye one cable in the middle of a run differently                              | The run splits, as a differently-dyed trim would                                                                               |        |
| 147 ★ | Put a Tool Cable beside a furnace, open a terminal                                                          | The W button appears and opens the furnace, exactly as a Tool Link does                                                        |        |

### Everything else round 4 built

| #     | Do                                                                                              | Expect                                                                                                                     | Result |
| ----- | ----------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------- | ------ |
| 148 ★ | Hang a Backpack Dock, empty; then dock a pack                                                    | A bracket, not a cube — plate, two arms, a shelf. The pack sits **inside** it and is readable from across a room            |        |
| 149 ★ | Dock a pack, **reload the world**, look at the dock                                              | The pack is still there and still drawn. Standing rule: every block that holds items gets a reload row                      |        |
| 150 ★ | Walk into an empty dock, and stand on its shelf                                                  | You cannot walk through the middle of it. Collision matches the bracket                                                    |        |
| 151 ★ | Config Card: right-click in air; sneak-scroll while holding it; write to slot 2, read from slot 1 | A chooser opens; the slot changes; each slot keeps its own setup                                                            |        |
| 152 ★ | Write a Config Card made **before this round** (from an old world), then edit it                  | Reads as slot 1, then migrates on the next write                                                                           |        |
| 153 ★ | Craft a Wireless Crafting Terminal, link it to a hub, open it, put items in the 3×3, close it     | Grid returns to the network, then to you. **Nothing on the floor**                                                          |        |
| 154 ★ | Artisan Bench: open the planner on something with missing ingredients, hover a row, press R       | JEI shows **that row's** recipe. It used to show whatever grid cell was hidden behind the panel                             |        |
| 155 ★ | Hover a row in the **Workstations** view and press R                                              | Nothing. A station row is a block at coordinates, not a recipe                                                              |        |
| 156 ★ | Drag an item from JEI into the node filter, the Hub's Filter tab, the Hub's Reserves tab, and the Salvage Bench's Automation tab | All four take it. A highlight appears only where a drop does something                                     |        |
| 157 ★ | Stock Node beside a furnace, target face set to **Top**                                          | Fills the furnace's **input** slot. On Facing it could only ever reach the fuel slot                                        |        |
| 158 ★ | Priority tab, axis set to **Mirrored**: drag a cluster to 10, then nudge it with the stepper      | Insert 10 / extract −10, and the derived number is drawn in copper. A nudge re-derives rather than drifting                 |        |
| 159 ★ | Tuner near a wall of 6 chests, then near a single chest in the open                               | One long box around the wall; twelve edges around the lone chest. Not a swarm per block                                     |        |
| 160 ★ | Place a block **from a world saved before this round** — a trim, a terminal, anything             | Works, and looks different. This is the round's one migration: the frame material is gone and everything falls back to the base coat |        |

---

## 3E. Config sweep — **one restart at the end**

Set all of these in `config/vstorage-server.toml`, restart once, then walk the rows.

| #   | Set                                                                                                             | Expect                                                                                                                                                     | Result |
| --- | --------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------- | ------ |
| 117 | `strict.noTopUpPass = true`, `strict.noContainerDefaults = true`, `colorSegregation = true`                     | Top-up pass gone (deposits ignore what a cluster already holds); tag defaults gone (everything at 0/0); differently-dyed trims refuse to connect           |        |
| 118 | `routingParticles = false`, `salvageBench.enabled = false`, `wireless.local = false`, `forceLoadChunks = false` | No deposit trails; salvage recipe **gone from JEI** and the block refuses to open; Resonators grant nothing; offline clusters come back when you walk away |        |

---

## What is deliberately not in here

- **Datagen consistency, unit tests and gametests.** `./gradlew build` and `./gradlew runGameTestServer` cover
  those and neither needs a person.
- **The Workstation Upgrade.** It is craftable and does nothing — a known gap, not a bug to report
  (`TASKLIST` B10). Do not test it; there is nothing to see.
- **Narration and full keyboard navigation.** Not built (`TASKLIST` B11).
- **Jade/WTHIT and Curios.** Not built (`TASKLIST` 4.11).

## If something fails

1. Say **what the screen actually did**, not what you concluded. _"The panel is stuck on Working it out… and
   only the stepper responds"_ is a diagnosis; _"crafting is broken"_ fits ten causes.
2. If several rows in one section fail together, say so — a whole section failing at once usually means one
   thing they all pass through, not five bugs.
3. **Did datagen run while the client was open?** If blocks will not break or drop, that is the first question.
   It has cost three results before.

## Where the old plans went

The eight plans this replaces are in git history at commit `2afac29` — `PHASE1`/`PHASE2`/`PHASE3` and their
303 recorded results included. Nothing is lost; it is one `git show` away if a result needs looking up.

## USER NOTES (FOR UPDATES)

BETTER UI, all the ui looks terrible as it is right now, improvements need to be made, example text overlays itself, looks bland, isnt intuitive, and is not user friendly. The ui needs to be more intuitive, and more visually appealing. i really like the extender terminal look https://modrinth.com/mod/extended-terminal, https://github.com/mc-myo-s-mod/ExtendedTerminal follow it but keep the colors and ui elements vanilla looking not like in ae2. also the importer exporter stock and backpack dock should have a better ux and ui especially

config card should store a couple configs taht are interchangable with shift scroll and a menu that opens on item use

the hub has a terrible ui, it should have clear tabs and no need to open the priotiy tab to select a cluster

there is no wireless crafting terminal, it should be added

crafting in the artisian bench still isnt compatible with jei

config item elements have no normaln names just opackage names, they should have normal names

provide me a list of block texturtes needed for the mod, an ENTIRE list for each and every face that has a texture, if a face has a backround also that, full list and if block should have a model eg backpack dock would look very good as a model instead of a block so items could be visible inside

add CABLES as were wanted in overwiew.md with inport and export and stock cables, and add a wrench that could unlink and break them instant with a right click, normanlly breakable too but needs time

remove recently added and durability sorting, and allow the sort to be rewersed so it can be sorted from z-a and a-z

add options for search to disable autofocus and jei link

everywhere where an item can be selected allow dragging from jei and searching with a list of items in the network

allow naming clusters, and opening them to list the storage blocks and items they contain, and allow changing the cluster name from the hub screen