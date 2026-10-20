# Every texture the mod uses, face by face

Asked for in round 4: _"provide me a list of block texturtes needed for the mod, an ENTIRE list for each and every
face that has a texture, if a face has a backround also that, full list and if block should have a model eg
backpack dock would look very good as a model instead of a block so items could be visible inside"_.

This is the complete inventory. It is derived from `data/VSModels.java` and the model templates in
`assets/vstorage/models/block/`, not from a list kept by hand — so if a block is added and this file is not
updated, the file is what is wrong.

## Where this stands right now

**The fifteen frame materials are gone** (§8.2), then the base coat landed (§8.1), then the base coat learned to
join itself (§8.6):

|                | Round 3 | After §8.2 | After §8.1 | **Now** |
| -------------- | ------- | ---------- | ---------- | -------------- |
| Block textures | 405     | 27         | 17         | **39**         |
| Block models   | 255     | 17         | 23         | **34 generated + 1 cable item** |
| Templates      | 3       | 3          | 8          | **10**         |
| Recipes        | ~90     | 30         | 43         | **45**         |

The 39 block textures are five connected base-coat tiles, six copper building tiles,
a narrow Rack frame, the cable collar, five cable role bands, six Backpack Dock parts, and fifteen role overlays. The decorative Base Coat Block keeps the border when alone
and joins matching exposed faces of full blocks, half/double slabs and stairs. Shape-aware meshes use the
same existing copper tiles at one texel per model pixel, with fixed two-pixel borders around the surface
silhouette. Slabs can join just the matching half of a full block's side. Native shape, culling and item
transforms remain; decorative forms carry no network state.

**All forty are drawn by code.** Each group has
a script in `tools/` that writes it, and the scripts are the source — to change a texture, change the script and
re-run it (§6 below). The placeholders derived from the old oak set are gone, and with them the two files this
section used to call knowingly wrong: the Wireless Crafting Terminal is now an oak handset with an amber grid
rather than a copy of the plain one's iron and cyan, and the Paint Brush is drawn.

**Undyed is copper, and the texture is not.** The base coat is drawn near-grey, as §8.5 requires, and an undyed
block multiplies it by `TrimColor.UNDYED_TINT` — the same multiply a dye does. Drawing copper into the texture
was the obvious alternative and it is the one that loses: a multiply only darkens, so blue over copper comes out a
near-black purple. Block item icons carry the same constant tint (`VSModels.blockItem`), and so does the Backpack
Dock, which takes no dye. The Armory Rack uses vanilla oak planks under a narrow spruce rim; the six Base Coat
building tiles are baked in copper.

**Rotated blocks are uvlocked.** Without it a Y rotation turned a terminal's top and bottom faces with the block,
so two terminals facing opposite ways drew one frame lit from the left beside one lit from the right, and the
brushed field stopped dead at the seam (the user's screenshot). `VSModels.orientable` and the six-way nodes add
uvlock to every turned facing, which keeps the up and down faces world-aligned whatever the facing — a
rotation-symmetric frame would have fixed the lighting and not the field.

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
| `block/base_building.png`        | no frame               | retained center-field source; copper baked in       |
| `block/base_building_framed.png` | all four edges         | decorative full block, slabs and stairs; copper baked in |
| `block/base_building/*.png`      | connected variants     | connected full/slab/stair surfaces; copper baked in |
| `block/rack_frame.png`           | thin outer rim         | Armory Rack over vanilla oak planks, all six faces  |
| `block/cable/collar.png`         | lip, groove, dark mouth | the rim where a cable's arm meets a non-cable block, and its open face |

`BuildingSurface` and `SurfaceFrame` generate non-overlapping visible patches from native half-block
occupancy. The shared item/fallback generator inherits vanilla item transforms and emits the same isolated
surface patches; world rendering also considers neighbour occupancy. Field UVs remain at native scale and
cut edges reuse existing frame strips without new bitmap art. Visible geometry and solid backing use separate
masks so inward stair tread/riser folds stay unframed on both faces, while outer edges retain their strips.
The old stretched `vs_framed_*` parents are removed.
`tools/check_building_surface_models.ps1 -MinecraftJar <official-client-jar>` verifies exact exposed-surface
coverage against vanilla volume, no duplicate patches, correct cullfaces and one-to-one UV scale.

**The cable's arms and core use `block/base/interior.png` directly**, sampled at each face's own position with no
UVs in the model. That is what makes a run seamless: an arm ending at x=16 and the next block's arm starting at x=0
sample u=0 and u=16 of a field that tiles, so no frame line appears at the block boundary. The collar is laid
out for the same position-derived sampling — its sides see only its outer 1.25 texels (the lip, then a quarter-pixel
of groove), and its open face sees 4.5..11.5, which is where the dark mouth is drawn. The five role bands,
`block/cable/band/<role>.png`, are untinted like the overlays and drawn by `generate_overlays.py`; a band's faces see
texels 1.25..3.25 in from the edge, so each is one colour with a darker ring 1 where it tucks under the collar. Both
kinds are picked out at mesh time by their sprite path (`FaceOverlayPart`), so a pack that moves them breaks the
filter.

All five carry `tintindex: 0` by inheritance — they are drawn on the same quads, so the dye multiplies over
whichever tile got chosen — and all five are on all six faces of every template.

**`block/base.png` is the only functional base-coat tile a model or a resource pack has to know about.** The other
four, plus the decorative block's four connected variants, reach the atlas through
**`assets/minecraft/atlases/blocks.json`**, because nothing references them at bake time. A pack that
replaces only `base.png` gets a mod whose lone blocks are repainted and whose walls are not, which is a legible
half-way state rather than a crash.

⚠ **That file lives under `assets/minecraft/`, not under `assets/vstorage/`, and it is not a typo.** An atlas
definition is looked up from the *atlas's* own id — the block atlas is `minecraft:blocks`, so the only path ever
read is `minecraft:atlases/blocks.json`. It sat under `assets/vstorage/` for a round and was simply never opened:
no warning, no log line, just four sprites missing from the atlas and a base coat drawn in missing-texture
magenta. `API-NOTES-26.2.md` §43 has the decompiled call chain and the mod jars that confirm the convention.

**All five come from `tools/generate_base_coat.py`, cut from one picture.** The script lays out small
arrangements of blocks — one alone, a run of three, a column of three, a 3×3, a plus — frames each *whole region*
with one rule, and crops the middle block out. So a quadrant of any tile is the same pixels its neighbouring
quadrant expects to meet, and an inside corner is the frame genuinely turning round a notch rather than a pixel
somebody placed. The old `docs/dev/gen-base-coat-tiles.ps1`, which stripped edges off a flat placeholder, is
deleted, as this section said it would be the day the base coat got a bevel.

What it draws: a **2-pixel frame** — a 1-pixel raised lip lit from the top-left, then a 1-pixel groove facing the
other way so the middle reads as sunken — around a **seamless 45° brushed field** twelve pixels across. The first
cut had a 2-pixel lip like the reference; the user asked for it thinner, and the twelve-pixel field it leaves is
exactly the `2..13` plate most overlays sit on. The frame rule is a Chebyshev
distance to the outside of the region, which for block-shaped regions is the straight skeleton: square outside
corners, mitred inside corners. The field is a function on the 16×16 torus, so it has no seam across any block or
quadrant edge.

**The field deliberately has no "strike".** The reference the user chose (Rechiseled's polished copper, see §5)
has one dark diagonal band per block, and at a 16-pixel period that band is the one component a wall repeats at
exactly the block pitch — a wall of them reads as a grid of stripes. Here that first harmonic is held to a fifth
of the second, and the brushing is carried by per-stroke streaks instead.

_5 files._

### 2.2 Role overlays

`Opacity` is what fraction of the 16×16 is not transparent in today's placeholder — see "Where this stands"
above for why that number is the useful one.

| Overlay                 | Block                                   | Faces by default         | Opacity  | Drawn as                                         |
| ----------------------- | --------------------------------------- | ------------------------ | -------- | ------------------------------------------------ |
| `overlay/terminal.png`  | Storage Terminal (§4.4)                 | front                    | 55%      | iron housing, cyan item list, keys               |
| `overlay/crafting.png`  | Crafting Terminal (§4.5)                | front                    | 55%      | oak housing, amber 3×3 grid and result           |
| `overlay/bench.png`     | Artisan Bench (§4.6)                    | front                    | 19%      | hammer over workpiece and table                  |
| `overlay/salvage.png`   | Salvage Bench (§4.14)                   | front                    | 33%      | split gear above collection tray                |
| `overlay/rack.png`      | Armory Rack (§4.13)                     | front                    | 26%      | breastplate and upright blade (on wood)         |
| `overlay/import.png`    | Import Node (§4.7)                      | front, **six-way**       | 34%      | iron socket and green inward marks               |
| `overlay/export.png`    | Export Node (§4.7)                      | front, **six-way**       | 34%      | iron socket and amber outward marks              |
| `overlay/stock.png`     | Stock Node (§4.7)                       | front, **six-way**       | 34%      | iron socket and blue fill level                  |
| `overlay/monitor.png`   | Storage Monitor (§4.8)                  | the two large faces      | **100%** | dark glass in an iron bezel — opaque on purpose  |
| `overlay/link.png`      | Storage Link (§4.2)                     | all six                  | 17%      | paired chain eyes and amethyst junction          |
| `overlay/hub.png`       | Network Hub (§4.1)                      | all six                  | 36%      | gold compass rose and amethyst center            |
| `overlay/tool_link.png` | Tool Link (§4.10)                       | all six                  | 11%      | open brass socket; dye shows through             |
| `overlay/resonator.png` | Resonator (§4.11)                       | all six                  | 22%      | open amethyst wave arcs                          |
| `overlay/uplink.png`    | Beacon Uplink (§4.11)                   | all six                  | 21%      | beacon beam rising from obsidian                 |
| `overlay/anchor.png`    | Echo Anchor (§4.11)                     | all six                  | 34%      | round deepslate setting and sculk eye            |

_15 files._

**The Storage Trim and the plain Cable have no overlay at all.** They are the base coat and nothing else, which is
both what wiring should look like and what makes a facade read best on them. **No cable wears an overlay at all
now** — the core carried its block form's role mark until the user asked for every cable to "match visually". A
cable's identity is the role band beside each collar (§2.1), and all six share the collar with its mouth. All six
cable item models are a straight length of pipe between two collars, with the band inside both on the five role
forms; placed cables still grow arms to neighbours.

**Why six of these have no front face**, and it is a design decision rather than an omission: a Resonator's range
is a sphere, an uplink's beacon can be in any direction, and which neighbour a Tool Link adopted is decided by
which neighbour has a screen. A front face on any of them would be pointing at one of six possible answers.

**The three nodes' overlays are seen from six angles**, including from directly above and below, because they use
vanilla's `ROTATION_FACING`. The four-way blocks' fronts are only ever seen from the side.

**`monitor` is opaque and has to be.** `vs_monitor.json` puts the overlay on the monitor's front *instead of* the
base coat, not over it, so a transparent pixel there is a hole in the block. Every other overlay now leaves the
frame showing; the placeholder `anchor` (100%) and `bench` (79%) were the two that did not.

**The cable forms used to see pixels 5 to 10** of their block form's overlay on the core's faces. They no longer
wear it (the note above), so nothing about these fifteen marks is constrained by a cable any more.

### 2.3 The templates

| Template                  | Shape                           | Overlay faces          | Blocks                                                                      |
| ------------------------- | ------------------------------- | ---------------------- | --------------------------------------------------------------------------- |
| `vs_cube.json`            | full cube                       | none                   | Storage Trim                                                                |
| `vs_cube_faced.json`      | full cube                       | model north            | Terminal, Crafting Terminal, both benches and the three nodes |
| `vs_rack.json`            | oak cube with spruce rim        | model north            | Armory Rack |
| `vs_cube_faced_all.json`  | full cube                       | all six                | Link, Hub, Tool Link, Resonator, Uplink, Anchor                             |
| `vs_monitor.json`         | plate, `z=14`→`16`              | the two large faces    | Storage Monitor                                                             |
| `vs_dock.json`            | tray: floor, walls, connector   | none                   | Backpack Dock (generated, `tools/generate_dock.py`)                         |
| `vs_cable.json`           | core, arm and collar per face   | none                   | Cable                                                                       |
| `vs_cable_faced.json`     | the same, band on the front arm | none                   | Import / Export / Stock Cable                                               |
| `vs_cable_faced_all.json` | the same, band on every arm     | none                   | Link Cable, Tool Cable                                                      |
| `vs_cable_item_faced.json` | pipe between two collars, bands | none                   | Link, Tool, Import, Export, Stock Cable items                               |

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
| Building tiles               | 6      |
| Rack frame                   | 1      |
| Role overlays               | 15     |
| **Block textures**          | **27** |
| Item textures (below)       | 13     |
| **Everything**              | **40** |

---

## 3. Item textures

Flat 16×16 sprites, no variants, no tint.

| Item                       | File                                                                                                                                                                                    |
| -------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Storage Chip               | `item/storage_chip.png`                                                                                                                                                                 |
| Storage Manual             | `item/storage_manual.png`                                                                                                                                                               |
| Tuner                      | `item/tuner.png`                                                                                                                                                                        |
| Paint Brush                | `item/paint_brush.png`                                                                                                                                                                  |
| Config Card                | `item/config_card.png`                                                                                                                                                                  |
| Wireless Terminal          | `item/wireless_terminal.png`                                                                                                                                                            |
| Wireless Crafting Terminal | `item/wireless_crafting_terminal.png` — the same handset as the plain one, in oak, with the amber grid        |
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

The silhouette came second, and then again: the first `block/vs_dock.json` was a back plate three pixels deep,
two arms and a shelf, and the user replaced it with a Blockbench tray (`models/tinted_backpack_dock.bbmodel`) — a
floor plate, a tall back wall, two stepped side walls, a low front ledge, and a raised square in the middle of the
floor. `tools/generate_dock.py` now writes the template from that file, **turned half a turn**, because as drawn its
back wall was on the model's north — the face every oriented block in the mod turns towards the player — so a
placed dock showed the player its back and hid the pack behind it.

**The shape is the model** (`DockGeometry`, checked against the model file by `DockGeometryTest`). The first shape
outlived the first model: the outline stood on the tray's open side at the bracket's size, and the tray's real back
wall could be walked through. `noOcclusion` stays, since a tray does not fill its block for the light engine.

**Its textures are its recipe** — copper, leather, iron (docs/BALANCE-SHEET.md):

| File                        | Where                                   | Tinted | Notes                                                        |
| --------------------------- | --------------------------------------- | ------ | ------------------------------------------------------------ |
| `block/base/interior.png`   | the walls' outer faces; the floor plate's edges | yes | the copper frame; the borderless field, so no stray frame lines |
| `block/dock/rim.png`        | every wall top but the ledge's          | yes    | the base coat's lit lip on both pixels — the light edge the lining's border turns down from |
| `block/dock/rim_ledge.png`  | the front ledge's top                   | yes    | lip on the outer pixel, groove on the inner: the one-pixel ledge has no lining border under it to carry the groove |
| `block/dock/leather.png`    | the floor's top and every wall's inner face | no | **hand-drawn** — `tools/generate_dock.py` never writes it; where each face samples it is `docs/dock-leather-map.png` |
| `block/dock/lining_back.png` | a skin over the back wall's leather    | yes    | the lining's two-pixel border along the back wall's top, turning down its exposed sides |
| `block/dock/lining_side.png` | skins over both side walls' leather    | yes    | the border along the stepped top, round the step and down the front edge; the posts are all border |
| `block/dock/connector.png`  | the raised square in the floor          | no     | a hopper head in vanilla's hopper palette; the pack stands on it |

**The rim turns the corner like a base-coat block's frame**: every wall top is lit lip on both pixels, and the
lip carries on over the inner edge into the lining's border, whose groove sits one pixel below it. The groove used to
be on the top's inner pixel; with the lining's own groove under it, that made two dark rows either side of every
inner edge — one thick dark band per wall, and a lone dark pixel notched into each front post's top. The top faces,
the leather faces and the lining skins are the only ones with UVs of their own, shifted half a texel along their horizontal axis: the
dock is built on half pixels, and position-derived sampling would have drawn each one-pixel line, and each hand-drawn
leather pixel, as two half-pixel smears. Everything else samples its texture at its own position.

**The leather is framed by a border of its own on every wall** — lip at the edge, groove inside, then leather,
the base coat's rule (a Chebyshev-distance band, so inside corners mitre) applied to each wall's inner silhouette.
It follows every edge that meets air: the top, the side walls' step, and their front edge; the floor and the back
wall are not edges. It is drawn on zero-thickness skins 0.03 in front of the leather, cutout and tinted, so the
leather under it stays the user's untouched sprite. The one-pixel front ledge has no skin: its inner face is the
rim's lip, because it samples the same row of any back sprite as the foot of the back wall does.

**The leather is the user's to draw.** It is sampled the way a full block's faces would be — on a wall's inner face
the top of the sprite is the top of the wall — so the parts overlap on the sprite, and `docs/dock-leather-map.png`
(rewritten by `tools/generate_dock.py` from the model) outlines what each part of the tray shows. *(The first lining also covered the walls' inner faces and had a stitched seam round the tray, and the
next put the groove on the floor beside each wall; the user had all three changed.)*

The two being separable is why the pack was visible a whole feature before the silhouette was; each silhouette
only changed where the renderer puts the pack — a hair proud of a cube's face, then three pixels inside the
bracket's arms, now standing on the connector in the middle of the tray.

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
  tint. **The undyed look is a tint, not the texture**: to change it, change `TrimColor.UNDYED_TINT` (and the
  preview's copy of it), not the PNG.
- **Draw all five base-coat tiles as one set.** §8.6 needs the same frame with its edges opened in four different
  combinations, and they only read as one surface if the frame's inner profile is identical in all five.
  `tools/generate_base_coat.py` does this by construction (§2.1); a resource pack drawing its own should crop
  its five from one drawing of a small wall for the same reason.
  - The pixel to be careful with is **`corner.png`**. It is not "the frame with all edges off"; it is the frame's
    *turn* — the pixels where a horizontal run's edge and a vertical run's edge would have met. Get it wrong and
    every inside corner in a base has a notch or a spur, which is the one artefact of this whole system that a
    player will notice from across a room.
  - A worked example of the target: Rechiseled's `copper_block_polished` (Fusion's `pieced` layout, five tiles in
    one 80×16 strip), which is the reference the user picked. Its frame is 3px — an outer raised lip lit from the
    top-left, then a 1px inverted line inside it so the middle reads as sunken — over a 45° brushed field. **Look,
    do not copy**: that repository ships no licence, so its pixels are not ours to take. Ours shares the profile
    idea and none of the pixels — they come out of `generate_base_coat.py`, and its field was changed on purpose
    (the "strike", §2.1).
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

---

## 6. How the art is made

Every texture is written by a script, from the repo root:

```bash
python tools/generate_textures.py
```

That runs the three generators in order and then rewrites `docs/texture-preview.png`. It needs Python 3 and
Pillow and nothing else. Each can also be run on its own:

| Script                                | Writes                                   | Notes                                                                 |
| ------------------------------------- | ---------------------------------------- | --------------------------------------------------------------------- |
| `tools/generate_base_coat.py`         | `block/base.png`, `block/base/*.png`, `block/base_building*.png`, `block/base_building/*.png`, `block/rack_frame.png`, `block/cable/collar.png` | five tiles, six copper building tiles, rack rim, cable collar |
| `tools/generate_cable_models.py`      | `models/block/vs_cable*.json`, `models/block/cable_item.json` | the only generated templates: one rule turned six ways |
| `tools/generate_overlays.py`          | `block/overlay/*.png`, `block/cable/band/*.png` | its `OVERLAYS` table lists all role marks, `CABLE_BANDS` the five cable bands |
| `tools/generate_items.py`             | `item/*.png`                             | the upgrades share one card; the handsets share one body              |
| `tools/generate_texture_preview.py`   | `docs/texture-preview.png`               | nothing ships from it — see below                                     |
| `tools/vs_art.py`                     | —                                        | shared palettes (vanilla materials) and pixel helpers                 |

**The preview is the closest thing to a test.** Nobody who generates these has a client, so the preview sheet
assembles walls the way the game does: `quadrant_tile` there is a port of `BaseCoatTile`, each face is four 8×8
quadrants picked by it from the PNGs on disk, and the dye is the same multiply `VSColors` applies. A seam that
shows on the sheet is one the game will draw. It is not proof — lighting, ambient occlusion and mipmapping are the
game's — which is why lane 1E of the test plan exists.

**Why scripts and not an editor.** A palette change, a frame profile, or a new block's overlay is an edit and a
re-run instead of forty files touched by hand; and a set that has to stay mutually consistent (five tiles,
five upgrade cards, two handsets) stays consistent because it is one function. Shapes where procedure loses — a
twelve-pixel cog, a sword on the diagonal — are written as explicit pixels or small ASCII stamps in the script,
which is still the source.

`tools/placeholder_textures.py` is deleted. It wrote the pre-§8.2 per-wood-variant files that no model has named
since round 4, and re-running it would have overwritten six of the drawn item sprites with placeholders.
