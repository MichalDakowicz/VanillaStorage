## 4. Uncraft recipes (§4.15)

Not crafting-table recipes — these are `vstorage:uncraft`, the Salvage Bench's data-driven half. Nine files, all
the same shape:

| Input | Output | Tier material returned |
| --- | --- | --- |
| `minecraft:netherite_axe` | `minecraft:diamond_axe` | `minecraft:netherite_ingot` |
| `minecraft:netherite_boots` | `minecraft:diamond_boots` | `minecraft:netherite_ingot` |
| `minecraft:netherite_chestplate` | `minecraft:diamond_chestplate` | `minecraft:netherite_ingot` |
| `minecraft:netherite_helmet` | `minecraft:diamond_helmet` | `minecraft:netherite_ingot` |
| `minecraft:netherite_hoe` | `minecraft:diamond_hoe` | `minecraft:netherite_ingot` |
| `minecraft:netherite_leggings` | `minecraft:diamond_leggings` | `minecraft:netherite_ingot` |
| `minecraft:netherite_pickaxe` | `minecraft:diamond_pickaxe` | `minecraft:netherite_ingot` |
| `minecraft:netherite_shovel` | `minecraft:diamond_shovel` | `minecraft:netherite_ingot` |
| `minecraft:netherite_sword` | `minecraft:diamond_sword` | `minecraft:netherite_ingot` |

Every one carries `neoforge:conditions: [vstorage:salvage_enabled]` and
`blocked_by: [minecraft:container, minecraft:bundle_contents]` — a shulker box with contents is never salvaged,
which is §5.6 (reject, never void) applied to a block whose whole job is destroying items.

**This is the entire uncraft table.** Nothing below netherite has a row, so the bench's data-driven half covers
exactly one tier. That needs a verdict during the rebalance: either netherite-only is the design, or the diamond
and iron tiers are simply missing.

---

## 5. Where the recipes and the spec disagree

`OVERVIEW §12` is the design table; the grids above are what ships. Five rows have drifted, and each needs a
decision — change the recipe, or change §12. Neither is the wrong answer; leaving them disagreeing is.

| Thing | §12 says | Ships as | Effect |
| --- | --- | --- | --- |
| **Import Node** | Storage Link + hopper | hopper + Chip | Cheaper by a copper block + an iron ingot |
| **Export Node** | Storage Link + dropper | dropper + Chip | Same |
| **Stock Node** | Export Node + comparator | dropper + Chip + comparator | Same net materials, but no longer a *tier above* Export — it is a sibling now |
| **Storage Monitor** | Storage Link + item frame + glass pane | 4 planks + glass pane + Chip | Much cheaper, and no longer reads as link-derived |
| **Armory Rack** | 4 planks + 2 Fe + Chip + 2 sticks | 4 planks + 4 iron nuggets + chest | **The only block with no chip at all**, so the only one not gated on the network |

The nodes are the big one. §12's version makes every IO block *a Storage Link plus a vanilla mover*, which is a
clean story — every point where items enter or leave is visibly a link underneath — and costs about 10 copper and
an iron ingot more each. The shipped version is a hopper with a chip in it, which is cheaper and says less.

---

## 6. Cost, sorted cheapest first

Everything reduced to raw materials. Chests and crafting tables expanded to planks; vanilla intermediates left
whole where they have a cost story of their own (grindstone, hopper, dropper, comparator, beacon).

| Thing | Raw cost | Chips |
| --- | --- | --- |
| Storage Trim ×8 | 6 copper + 1 redstone + 1 iron nugget | 0 |
| Cable, Link/Tool/Import/Export/Stock Cable | free — a conversion, not a craft | 0 |
| Paint Brush | 1 stick + 1 copper + 1 wool | 0 |
| Tuner | 1 iron + 1 amethyst + 1 stick | 0 |
| **Storage Chip** | 1 amethyst + 1 copper + 1 redstone | — |
| Config Card ×4 | 4 paper | 1 |
| Storage Manual | 1 book | 1 |
| Armory Rack | 12 planks + 4 iron nuggets | **0** |
| Storage Monitor | 4 planks + 1 glass pane | 1 |
| Storage Terminal | 12 planks | 1 |
| Sub-recipe / Substitution upgrade | 1 book / 1 lapis | 1 |
| Crafting Terminal | 16 planks | 1 |
| Bulk upgrade | 8 planks | 1 |
| Backpack Dock | 11 planks + 2 leather | 1 |
| Import / Export Node | 1 hopper / 1 dropper | 1 |
| Stock Node | 1 dropper + 1 comparator | 1 |
| Speed upgrade | 9 redstone | 1 |
| Storage Link | 9 copper + 1 iron | 1 |
| Workstation upgrade | 9 iron | 1 |
| Resonator | 4 amethyst + 4 copper | 1 |
| Tool Link | 9 iron + 4 amethyst | 1 |
| Salvage Bench | 11 iron + 1 grindstone | 1 |
| Network Hub | 9 iron + 9 redstone | **2** |
| Wireless Terminal | 12 planks + 1 ender pearl + 4 amethyst | 1 |
| Wireless Crafting Terminal | + 4 planks on the above | 1 |
| Echo Anchor | 4 echo shards + 4 amethyst | 1 |
| Artisan Bench | 16 planks + 9 iron | **3** |
| Beacon Uplink | 9 diamonds + 12 amethyst + 4 copper **+ a standing beacon** | 1 |

### What this column says about progression

**Chips are the mod's only tier signal, and they run 0 → 1 → 2 → 3.** Twenty of twenty-three blocks sit at
exactly one. Only the Network Hub (2) and the Artisan Bench (3) are above it; Storage Trim, the six cables and
the Armory Rack are below.

Three tiers across twenty-three blocks is flat. If a felt progression is wanted, this is the column where it is
missing — and the two obvious handles are the chip's own price (it moves all 21 recipes at once) and giving the
late blocks a second or third chip the way the Hub and the Bench already have.

**Three of the five upgrades cost almost nothing.** Book, lapis and eight planks against nine redstone and nine
iron, for slots that gate broadly equal value — and Speed, the dearest but one, is the only one you buy three of.

**The Beacon Uplink's recipe is not its price.** The beacon beside it is 164 mineral blocks; the crafting grid
asks for a diamond block and some amethyst. Anyone reading the recipe alone will misjudge that tier badly.

---

## 7. Texture worklist

### 7.1 Block textures — 17 files, every one a placeholder

There is **one base coat plus sixteen role overlays**, and a new block costs exactly one new file. `base.png` is
the old `storage_trim.png` unchanged; each overlay is the pixels of an old decorated face minus that block's own
plain side. That derivation is why the opacity column is the useful signal: **an overlay that came out nearly
opaque is not a decoration, it is the old texture with a hole punched in it.**

| File | Block(s) | Faces | Opacity | Draw order |
| --- | --- | --- | --- | --- |
| `overlay/monitor.png` | Storage Monitor | the two large faces | **100%** | **1st** — no base coat shows through at all. Keep the centre quiet: a count and an item are drawn over it every frame |
| `overlay/anchor.png` | Echo Anchor | all six | **100%** | **2nd** — same problem, no split has happened yet |
| `overlay/bench.png` | Artisan Bench | front | **79%** | **3rd** |
| `overlay/hub.png` | Network Hub | all six | 62% | |
| `overlay/uplink.png` | Beacon Uplink | all six | 59% | must not be mistakable for `resonator` — one has a radius, the other works anywhere |
| `overlay/tool_link.png` | Tool Link, Tool Cable | all six | 56% | |
| `overlay/resonator.png` | Resonator | all six | 56% | see `uplink` |
| `overlay/terminal.png` | Storage Terminal | front | 55% | one of the four that share a base coat exactly |
| `overlay/crafting.png` | Crafting Terminal | front | 55% | same four |
| `overlay/salvage.png` | Salvage Bench | front | 45% | same four |
| `overlay/import.png` | Import Node, Import Cable | front — **any of six** | 44% | seen from directly above and below |
| `overlay/export.png` | Export Node, Export Cable | front — **any of six** | 44% | same |
| `overlay/stock.png` | Stock Node, Stock Cable | front — **any of six** | 44% | same |
| `overlay/dock.png` | Backpack Dock | the plate's inner face | 41% | a backpack renders in front of it |
| `overlay/rack.png` | Armory Rack | front | 33% | |
| `overlay/link.png` | Storage Link, Link Cable | all six | 14% | the thinnest, and correctly so |
| `block/base.png` | **every block in the mod** | all six, tinted `tintindex: 0` | — | **last, once the recipes settle** — it is the whole set at once, and redrawing it redraws everything |

### 7.2 Rules that constrain the art

- **Draw the base coat undyed** — greyscale or near it. It carries the tint index and the dye is multiplied over
  it at render time; a base coat that is already strongly coloured cannot be dyed convincingly.
- **Overlays carry no tint** and are the half allowed to be saturated. A dyed terminal tints its frame and keeps
  its screen the colour it was drawn. That split is the entire point.
- **Leave alpha in every overlay.** Full coverage kills the base coat, kills the dye, and kills every facade
  underneath — the block goes back to owning its whole appearance, which is what §8.1 undid.
- **The overlay is where a block's identity lives.** Terminal, Crafting Terminal, Artisan Bench and Salvage
  Bench share a base coat *exactly*. Nothing else tells them apart, at 16×16, with alpha, over a background they
  do not control, from eight blocks away.
- **`base.png`'s outer two rows and columns are the Storage Monitor's frame edge.** That border has to work as a
  frame as well as as part of a full face.
- **Storage Trim and the plain Cable have no overlay.** Base coat only — which is what wiring should look like
  and what makes a facade read best.

### 7.3 Item textures — 13 files, 2 knowingly wrong

| File | Status |
| --- | --- |
| `item/wireless_crafting_terminal.png` | ⚠ **byte-for-byte copy of `wireless_terminal.png`.** The two sit in the same hotbar and must be distinguishable at a glance. The worst art problem in the mod |
| `item/paint_brush.png` | ⚠ a crude generated brush shape. Reads as a brush and as nothing else in the mod — enough to test with, not enough to ship |
| `item/storage_chip.png` | drawn |
| `item/storage_manual.png` | drawn |
| `item/tuner.png` | drawn |
| `item/config_card.png` | drawn |
| `item/wireless_terminal.png` | drawn |
| `item/backpack_terminal_upgrade.png` | drawn |
| `item/sub_recipe_upgrade.png` | drawn — the five upgrades must be told apart in a four-slot row |
| `item/substitution_upgrade.png` | drawn — same |
| `item/speed_upgrade.png` | drawn — same |
| `item/bulk_upgrade.png` | drawn — same |
| `item/workstation_upgrade.png` | drawn — same |

### 7.4 Model work proposed but not built (`TEXTURES.md` §4)

None of these needs a new texture.

| Block | Proposal | Cost |
| --- | --- | --- |
| Storage Monitor | recess the frame and float the item a pixel proud, like an item frame, so a wall of them reads across a room | template edit |
| Artisan Bench, Salvage Bench | a raised top and visible legs, so they read as furniture rather than as cubes with a picture of a workbench on one side | 1 new template + 2 models |
| Backpack Dock | **done** — `vs_dock`, plus the pack rendered inside it | — |
| Storage Trim | **leave it a cube, deliberately.** It is placed by the hundred, it takes facades, and its job is to be quiet. Depth would fight every facade and cost a mesh per trim | — |

---

## 8. Where to change what

| Change | File | Then |
| --- | --- | --- |
| A recipe | `src/main/java/vstorage/data/VSRecipes.java` | `./gradlew runServerData`, commit `src/generated/` |
| A block's material, hardness, sound | `src/main/java/vstorage/registry/VSBlocks.java` | `./gradlew compileJava` |
| An item's stack size | `src/main/java/vstorage/registry/VSItems.java` | `./gradlew compileJava` |
| Which template or overlay a block uses | `src/main/java/vstorage/data/VSModels.java` | `./gradlew runData`, commit `src/generated/` |
| A template's geometry | `src/main/resources/assets/vstorage/models/block/vs_*.json` | nothing — hand-written, not generated |
| A texture | `src/main/resources/assets/vstorage/textures/{block,block/overlay,item}/` | nothing — no datagen involved |
| The design table these are measured against | `docs/OVERVIEW.md` §12 | update §5 above |

⚠ **Never run datagen with a dev client open.** Phase 2 lost three test results to it: the client had the new
generated data and the old compiled classes, `minecraft:mineable/pickaxe` failed to load entirely, and nothing in
the world could be mined.
