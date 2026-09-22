# Every texture the mod uses, face by face

Asked for in round 4: _"provide me a list of block texturtes needed for the mod, an ENTIRE list for each and every
face that has a texture, if a face has a backround also that, full list and if block should have a model eg
backpack dock would look very good as a model instead of a block so items could be visible inside"_.

This is the complete inventory. It is derived from `data/VSModels.java` and the eight model templates in
`assets/vstorage/models/block/`, not from a list kept by hand — so if a block is added and this file is not
updated, the file is what is wrong.

## Where this stands right now

**The fifteen frame materials are gone** (§8.2), then the base coat landed (§8.1), then the base coat learned to
join itself (§8.6):

|                | Round 3 | After §8.2 | After §8.1 | **Now (§8.6)** |
| -------------- | ------- | ---------- | ---------- | -------------- |
| Block textures | 405     | 27         | 17         | **21**         |
| Block models   | 255     | 17         | 23         | **23**         |
| Templates      | 3       | 3          | 8          | **8**          |
| Recipes        | ~90     | 30         | 43         | **43**         |

Twenty-one files, and they are **one base coat in five tiles plus sixteen role overlays**. A new block still costs
one file: an overlay. The base coat is shared by every block in the mod, so redrawing it redraws the whole set at
once — which is the point, and also the reason the user chose to pick it last, once the recipes are final. §8.6
raised the base coat's own cost from one file to five, and left every other number alone: the four extra tiles are
chosen at render time, so no model names them and no model had to change.

**Every one of the twenty-one is a placeholder derived from the old oak set, not drawn.** The derivation was
mechanical: `overlay/<role>.png` is the pixels of the old decorated face that differed from that block's own
undecorated side texture, and `base.png` is the old `storage_trim.png` unchanged. That gives something with the
right silhouette in the right place, and it means the opacity column below is a genuinely useful signal — an
overlay that came out nearly opaque is not a decoration, it is the old texture with a hole punched in it, and it
is the one that most needs drawing.

**Two files are knowingly wrong beyond that:**

- `item/wireless_crafting_terminal.png` is a byte-for-byte copy of the plain terminal's sprite. The two sit in the
  same hotbar and have to be distinguishable.
- `item/paint_brush.png` is a crude generated brush shape. It reads as a brush and as nothing else in the mod,
  which is enough to test with and not enough to ship.

---

## 1. How a face gets its picture

Four things combine now, and only two are files.

1. **The base coat** — `block/base.png`, one file, on all six faces of every block. It carries
   `"tintindex": 0`, so the dye is multiplied over it at render time (§8, `client/VSColors.java`). **It must be
   drawn as if undyed** — greyscale or near-greyscale — because a texture that is already strongly coloured cannot
   be dyed convincingly.
2. **The role overlay** — `block/overlay/<role>.png`, a transparent 16×16 saying what the block _is_. Drawn as a
   second quad at the same coordinates, inflated by 0.03 of a texel so it does not z-fight with the base coat
   underneath. **It carries no tint index**, deliberately: a dyed terminal tints its frame and keeps its screen the
   colour it was drawn.
3. **Which faces the overlay is on.** A block you stand at carries it on its model's front, which the blockstate's
   rotation aims; a block with no front carries it on all six. §8.3's Paint Brush can then _hide_ any of them per
   block, which is a filter over quads the model already baked (`client/render/FaceOverlayPart.java`) rather than a
   blockstate property. Hiding hides the overlay only — the base coat stays, so the block is still a block.
4. **The facade.** Any paintable block can be told to draw a _donor block's_ model in place of its base coat
   (`client/render/PaintedBlockModel.java`) — **and it keeps its overlay**. That is the one case where a face has a
   background that is not ours: a terminal disguised as oak planks still has its screen, so a camouflaged wall
   stays usable. The Tuner is what reveals what is underneath.

### The overlay is where a block's identity lives

Four terminals and benches sit next to one another in a wall and share a base coat exactly. **The overlay is the
only thing that tells them apart**, which raises the bar on it compared with the old per-block textures: it has to
work at 16×16, with alpha, over a background it does not control, from eight blocks away.

---

## 2. Block textures

### 2.1 The base coat

Five files, one authored and four derived. Only the first is named by a model; §8.6 picks between them per face —
and, at an inside corner, per quarter of a face — from the neighbours a block has.

| File                       | Frame drawn on         | Used where                                              |
| -------------------------- | ---------------------- | ------------------------------------------------------- |
| `block/base.png`           | all four edges         | a lone block; also **every item icon and particle**     |
| `block/base/row.png`       | top and bottom         | a horizontal run                                        |
| `block/base/column.png`    | left and right         | a vertical run                                          |
| `block/base/interior.png`  | nothing                | buried in a wall                                        |
| `block/base/corner.png`    | the corner elbows only | an inside corner, the frame turning round a notch        |

All five carry `tintindex: 0` by inheritance — they are drawn on the same quads, so the dye multiplies over
whichever tile got chosen — and all five are on all six faces of every template.

**`block/base.png` is the only one a model or a resource pack has to know about.** The other four reach the atlas
through **`assets/minecraft/atlases/blocks.json`**, because nothing references them at bake time. A pack that
replaces only `base.png` gets a mod whose lone blocks are repainted and whose walls are not, which is a legible
half-way state rather than a crash.

⚠ **That file lives under `assets/minecraft/`, not under `assets/vstorage/`, and it is not a typo.** An atlas
definition is looked up from the *atlas's* own id — the block atlas is `minecraft:blocks`, so the only path ever
read is `minecraft:atlases/blocks.json`. It sat under `assets/vstorage/` for a round and was simply never opened:
no warning, no log line, just four sprites missing from the atlas and a base coat drawn in missing-texture
magenta. `API-NOTES-26.2.md` §43 has the decompiled call chain and the mod jars that confirm the convention.

**The four derived ones come from `docs/dev/gen-base-coat-tiles.ps1`**, not from a drawing. It reads `base.png`,
finds the fill in the middle and the inset band around it, and writes out the same picture with the relevant edges
of the band replaced by fill. That works because the placeholder is a flat fill inside a uniform 1px border. It
will **not** work on a real base coat with a bevel or a brushed field: when somebody draws one per §8.5, all five
are drawn as a set and the script is deleted. See §5 below.

_5 files._

### 2.2 Role overlays

`Opacity` is what fraction of the 16×16 is not transparent in today's placeholder — see "Where this stands"
above for why that number is the useful one.

| Overlay                 | Block                                   | Faces by default         | Opacity  |
| ----------------------- | --------------------------------------- | ------------------------ | -------- |
| `overlay/terminal.png`  | Storage Terminal (§4.4)                 | front                    | 55%      |
| `overlay/crafting.png`  | Crafting Terminal (§4.5)                | front                    | 55%      |
| `overlay/bench.png`     | Artisan Bench (§4.6)                    | front                    | **79%**  |
| `overlay/salvage.png`   | Salvage Bench (§4.14)                   | front                    | 45%      |
| `overlay/rack.png`      | Armory Rack (§4.13)                     | front                    | 33%      |
| `overlay/dock.png`      | Backpack Dock (§4.9)                    | the bracket's back plate | 41%      |
| `overlay/import.png`    | Import Node (§4.7), Import Cable        | front, **six-way**       | 44%      |
| `overlay/export.png`    | Export Node (§4.7), Export Cable        | front, **six-way**       | 44%      |
| `overlay/stock.png`     | Stock Node (§4.7), Stock Cable          | front, **six-way**       | 44%      |
| `overlay/monitor.png`   | Storage Monitor (§4.8)                  | the two large faces      | **100%** |
| `overlay/link.png`      | Storage Link (§4.2), Link Cable (§4.16) | all six                  | 14%      |
| `overlay/hub.png`       | Network Hub (§4.1)                      | all six                  | 62%      |
| `overlay/tool_link.png` | Tool Link (§4.10), Tool Cable (§4.16)   | all six                  | 56%      |
| `overlay/resonator.png` | Resonator (§4.11)                       | all six                  | 56%      |
| `overlay/uplink.png`    | Beacon Uplink (§4.11)                   | all six                  | 59%      |
| `overlay/anchor.png`    | Echo Anchor (§4.11)                     | all six                  | **100%** |

_16 files._

**The Storage Trim and the plain Cable have no overlay at all.** They are the base coat and nothing else, which is
both what wiring should look like and what makes a facade read best on them. **No cable form has art of its own** —
§4.16's whole cheapness argument is that a Link Cable is a Storage Link, so it wears the link's marking on a
slimmer model.

**Why six of these have no front face**, and it is a design decision rather than an omission: a Resonator's range
is a sphere, an uplink's beacon can be in any direction, and which neighbour a Tool Link adopted is decided by
which neighbour has a screen. A front face on any of them would be pointing at one of six possible answers.

**The three nodes' overlays are seen from six angles**, including from directly above and below, because they use
vanilla's `ROTATION_FACING`. The four-way blocks' fronts are only ever seen from the side.

**`monitor` and `anchor` are the two to draw first.** Both came out fully opaque, which means the placeholder has
no base coat showing through it at all — they are the two files where the split has not actually happened yet.
`bench` at 79% is the next one.

### 2.3 The templates

| Template                  | Shape                           | Overlay faces          | Blocks                                                                      |
| ------------------------- | ------------------------------- | ---------------------- | --------------------------------------------------------------------------- |
| `vs_cube.json`            | full cube                       | none                   | Storage Trim                                                                |
| `vs_cube_faced.json`      | full cube                       | model north            | Terminal, Crafting Terminal, both benches, Armory Rack, and the three nodes |
| `vs_cube_faced_all.json`  | full cube                       | all six                | Link, Hub, Tool Link, Resonator, Uplink, Anchor                             |
| `vs_monitor.json`         | plate, `z=14`→`16`              | the two large faces    | Storage Monitor                                                             |
| `vs_dock.json`            | bracket: plate, two arms, shelf | the plate's inner face | Backpack Dock                                                               |
| `vs_cable.json`           | six-pixel core, arm per face    | none                   | Cable                                                                       |
| `vs_cable_faced.json`     | the same                        | core's north face      | Import / Export / Stock Cable                                               |
| `vs_cable_faced_all.json` | the same                        | all six of the core    | Link Cable, Tool Cable                                                      |

`particle` is `#base` on all four, so break and step particles take the base coat's colours — and follow the
donor's instead while a facade is on.

**The monitor's edge faces sample a 2-pixel strip** of the base coat (`0,0,16,2`, `14,0,16,16`, …), so on that
block only the outer two pixel rows and columns of `base.png` are visible. That constrains the base coat: its
border has to work as a frame edge as well as as a full face.

**The monitor's cullface moved in this round.** The quad at `z=14` — the visible one — used to declare
`cullface: north`, which meant a solid block standing where the player looks from culled the screen. The cullface
is now on the `z=16` quad, the one against the wall.

**The count and the assigned item are drawn on top at runtime** by `client/render/StorageMonitorRenderer.java` —
they are not part of any texture, and `overlay/monitor.png` is the background they sit on. Keep its centre quiet.

### 2.4 Grand total

| Group                       | Files  |
| --------------------------- | ------ |
| Base coat — authored        | 1      |
| Base coat — derived (§8.6)  | 4      |
| Role overlays               | 16     |
| **Block textures**          | **21** |
| Item textures (below)       | 13     |
| **Everything**              | **34** |

---

## 3. Item textures

Flat 16×16 sprites, no variants, no tint.

| Item                       | File                                                                                                                                                                                    |
| -------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Storage Chip               | `item/storage_chip.png`                                                                                                                                                                 |
| Storage Manual             | `item/storage_manual.png`                                                                                                                                                               |
| Tuner                      | `item/tuner.png`                                                                                                                                                                        |
| Paint Brush                | `item/paint_brush.png` — **placeholder**: a generated brush shape, not drawn                                                                                                            |
| Config Card                | `item/config_card.png`                                                                                                                                                                  |
| Wireless Terminal          | `item/wireless_terminal.png`                                                                                                                                                            |
| Wireless Crafting Terminal | `item/wireless_crafting_terminal.png` — **placeholder**: a byte-for-byte copy of the plain terminal's sprite. The two sit in the same hotbar and have to be distinguishable at a glance |
| Backpack Terminal Upgrade  | `item/backpack_terminal_upgrade.png`                                                                                                                                                    |
| Sub-recipe Upgrade         | `item/sub_recipe_upgrade.png`                                                                                                                                                           |
| Substitution Upgrade       | `item/substitution_upgrade.png`                                                                                                                                                         |
| Speed Upgrade              | `item/speed_upgrade.png`                                                                                                                                                                |
| Bulk Upgrade               | `item/bulk_upgrade.png`                                                                                                                                                                 |
| Workstation Upgrade        | `item/workstation_upgrade.png`                                                                                                                                                          |

Every **block** item uses its own block model as its inventory icon, and that works precisely because a block is
baked with the overlay it is designed with rather than with all six: an oriented block's overlay is on its model's
north face, which is the face vanilla's own `block/block` gui transform turns towards you — the same reason a
furnace icon shows its front. A block baked with six screens would be a hotbar cube with a screen on every side.
So there are no block-item sprites and none are needed.

---

## 4. Blocks that should be models rather than cubes

The user named one and the reasoning generalises. Each of these is a **proposal, not built** — they are listed in
the order the payoff justifies the work.

### 4.1 Backpack Dock — asked for by name, and now built

> _"backpack dock would look very good as a model instead of a block so items could be visible inside"_

A dock holds exactly one container item (§4.9) and its whole purpose is that you can see your pack is in it. As a
full cube, a wall of docks is indistinguishable from a wall of anything else, and whether a dock is loaded is only
answerable by clicking it.

**Done, in two halves a feature apart.** The pack came first, rendered by
`client/render/BackpackDockRenderer.java` — two thirds size, flattened — which is the part a player asked to see
and which needed no new art. It also needed the dock's block entity to start syncing what it holds; `setChanged`
marks a chunk for saving and tells no client, which is the same mistake the facade sync made in the same round.

The silhouette came second: `block/vs_dock.json` is a back plate three pixels deep against the wall, two
two-pixel arms and a shelf across the bottom, with `overlay/dock.png` on the plate you see through the gap. It
needed a matching collision shape on `BackpackDockBlock` — a dock you can walk through the middle of while it
looks solid is the same class of bug §4.16 avoids by making a facaded cable a full cube — and `noOcclusion` on the
block, since a bracket does not fill its block for the light engine. **No new textures**, exactly as proposed.

The two being separable is why the pack was visible a whole feature before the bracket was; the only thing the
bracket changed in the renderer is how far along its facing the pack sits, from a hair proud of a cube's face to
three pixels in, framed by the arms.

### 4.2 Storage Monitor — already half a model, and the half that is missing shows

It has a thin template and a renderer, and the thing it draws is a number. What it does not draw is the _item_ at
a size worth looking at. A recessed frame with the item floating a pixel proud of it — again like an item frame —
would make a wall of monitors readable from across a room, which is the entire point of the block.

No new textures; the 2-pixel edge strip is already the right shape for a frame.

### 4.3 Artisan Bench and Salvage Bench — workbench silhouettes

Both are blocks you stand at, and both are currently cubes with a picture of a workbench on one side. A vanilla
crafting table gets away with that because everyone already knows it; a new block does not. A model with a raised
top surface and visible legs would read as furniture at a glance.

New template plus one model each. No new textures — the overlay moves onto the top's edge.

### 4.4 Storage Trim — the one that should stay a cube

Worth saying explicitly, because it is the block there is most of. A trim is wiring: it is placed by the hundred,
it takes facades, and its job is to be visually quiet. A model with depth would fight every facade it wears and
cost a mesh per trim in a base that may have thousands. **Leave it a cube.** §4.16's cables are the slim option,
and they are a separate block rather than a thinner trim for exactly this reason.

---

## 5. Notes for whoever redraws these

- **Draw the base coat undyed.** It carries the tint index; a saturated base coat cannot be dyed. Greys with a
  hint of the material's hue is the right register — look at how vanilla's own `white_wool` behaves under a banner
  tint.
- **Draw all five base-coat tiles as one set, and delete the generator.** §8.6 needs the same frame with its
  edges opened in four different combinations, and they only read as one surface if the frame's inner profile is
  identical in all five. Draw `base.png` first — it is the lone block, the item icon and the particle — then take
  its edges off rather than redrawing the middle. `docs/dev/gen-base-coat-tiles.ps1` can only do that while the
  interior is a flat fill, so it goes the moment the interior has anything in it.
  - The pixel to be careful with is **`corner.png`**. It is not "the frame with all edges off"; it is the frame's
    *turn* — the pixels where a horizontal run's edge and a vertical run's edge would have met. Get it wrong and
    every inside corner in a base has a notch or a spur, which is the one artefact of this whole system that a
    player will notice from across a room.
  - A worked example of the target, at a thicker frame than ours: Rechiseled's `copper_block_polished` (Fusion's
    `pieced` layout, five tiles in one 80×16 strip). Its frame is 3px — an outer raised lip lit from the top-left,
    then a 1px inverted line inside it so the middle reads as sunken — over a seamless 45° brushed field. **Look,
    do not copy**: that repository ships no licence, so its pixels are not ours to take.
- **Draw the overlays in their own colours.** They carry no tint index, so they are _not_ dyed, and they are the
  half of the block that is allowed to be saturated. That is the whole reason for the split.
- **The overlay is what identifies the block.** A Storage Terminal, a Crafting Terminal, an Artisan Bench and a
  Salvage Bench share a base coat exactly and are told apart _only_ by their overlay. They must be
  distinguishable at a glance and at a distance, not by reading a small detail.
- **Leave alpha where the frame should show.** An overlay that covers its whole 16×16 defeats the split: the base
  coat stops being visible, a facade stops changing anything under it, and the block goes back to owning its whole
  appearance. The opacity column in §2.2 is the check.
- **The three nodes' overlays are seen from six angles**, including from directly above and below.
- **The base coat's border doubles as the monitor's frame.** Only its outer two pixel rows and columns are visible
  on that block.
- **Leave `overlay/monitor.png`'s centre quiet.** A count and an item are drawn over it every frame.
