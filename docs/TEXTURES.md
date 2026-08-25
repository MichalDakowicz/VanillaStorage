# Every texture the mod uses, face by face

Asked for in round 4: _"provide me a list of block texturtes needed for the mod, an ENTIRE list for each and every
face that has a texture, if a face has a backround also that, full list and if block should have a model eg
backpack dock would look very good as a model instead of a block so items could be visible inside"_.

This is the complete inventory. It is derived from `data/VSModels.java` and the three model templates in
`assets/vstorage/models/block/`, not from a list kept by hand — so if a block is added and this file is not
updated, the file is what is wrong.

## Where this stands right now

**The fifteen frame materials are gone** (§8.2), and with them fourteen fifteenths of the textures:

| | Then | Now | Next |
| --- | --- | --- | --- |
| Block textures | 405 | **27** | ~14 |
| Models | 255 | **17** | 17 |
| Recipes | ~90 | **30** | 30 |

The 27 are the old oak set, kept as an interim so the game still draws something while the **base coat** lands.
§8.1 is the destination: one shared background plus one transparent overlay per role, which takes 27 to about 14
and makes a new block cost one file instead of thirty. Until that lands, every block still owns its whole
appearance — the tables below describe what is on disk today, not what §8.1 asks for.

**One file is knowingly wrong:** `item/wireless_crafting_terminal.png` is a byte-for-byte copy of the plain
terminal's sprite. The two sit in the same hotbar and have to be distinguishable.

---

## 1. How a face gets its picture

Three things combine, and only the first is a file:

1. **The texture**, per block per frame material.
2. **The tint.** Every face of every one of our block models carries `"tintindex": 0`, and the dye is multiplied
   over it at render time (§8, `client/VSColors.java`). **So every texture must be drawn as if undyed — greyscale
   or near-greyscale in the parts meant to take colour.** A texture that is already strongly coloured cannot be
   dyed convincingly, and a face with no tint index cannot be dyed at all, which is why our own `tinted_*`
   templates exist rather than vanilla's `cube_all`.
3. **The facade.** Any block in `vstorage:facadeable` can be told to draw a _donor block's_ model instead
   (`client/render/FacadeModel.java`), so its own textures are simply not drawn while a facade is on. That is the
   one case where a face has a "background": the facade is the whole picture, and the Tuner is what reveals what
   is underneath.

### There is one of each

There used to be fifteen of every texture below, one per frame material, cycled by sneak-scrolling a placed
block. §8.2 removed the materials, the gesture and the blockstate property together, so `storage_trim` now means
exactly one file: `storage_trim.png`. Appearance is facades and dyes.

---

## 2. Block textures, by model shape

### 2.1 Plain cubes — one texture on all six faces

Template `block/tinted_cube_all.json`. Texture slot `#all`. All six faces cull normally.

| Block         | Texture stem          | Files |
| ------------- | --------------------- | ----- |
| Storage Trim  | `block/storage_trim`  | 1     |
| Storage Link  | `block/storage_link`  | 1     |
| Network Hub   | `block/network_hub`   | 1     |
| Tool Link     | `block/tool_link`     | 1     |
| Resonator     | `block/resonator`     | 1     |
| Beacon Uplink | `block/beacon_uplink` | 1     |
| Echo Anchor   | `block/echo_anchor`   | 1     |

**Why these have no front face**, and it is a design decision rather than an omission: a Resonator's range is a
sphere, an uplink's beacon can be in any direction, and which neighbour a Tool Link adopted is decided by which
neighbour has a screen. A front face on any of them would be pointing at one of six possible answers.

_Subtotal: 7 files._

### 2.2 Oriented cubes — a front, and one texture for everything else

Template `block/tinted_cube_orientable.json`. Three slots, two files:

| Slot     | Faces it covers         | File                         |
| -------- | ----------------------- | ---------------------------- |
| `#front` | north (the facing side) | `<stem>_front.png` |
| `#side`  | south, west, east       | `<stem>.png`       |
| `#top`   | up **and down**         | `<stem>.png`       |

`particle` is `#front`, so break particles take the front's colours.

Note `#top` and `#side` are the same file: these blocks read as a framed panel with a face on one side, and a
separate top would be a third texture that nothing looks at. **If the redraw wants a distinct top, that is a
template change as well as a file** — the slot already exists, it just points at the side texture.

| Block             | Stems                                          | Files | Rotation           |
| ----------------- | ---------------------------------------------- | ----- | ------------------ |
| Storage Terminal  | `storage_terminal`, `storage_terminal_front`   | 2     | 4-way (horizontal) |
| Crafting Terminal | `crafting_terminal`, `crafting_terminal_front` | 2     | 4-way              |
| Artisan Bench     | `artisan_bench`, `artisan_bench_front`         | 2     | 4-way              |
| Salvage Bench     | `salvage_bench`, `salvage_bench_front`         | 2     | 4-way              |
| Armory Rack       | `armory_rack`, `armory_rack_front`             | 2     | 4-way              |
| Backpack Dock     | `backpack_dock`, `backpack_dock_front`         | 2     | 4-way              |
| Import Node       | `import_node`, `import_node_front`             | 2     | **6-way**          |
| Export Node       | `export_node`, `export_node_front`             | 2     | **6-way**          |
| Stock Node        | `stock_node`, `stock_node_front`               | 2     | **6-way**          |

The three nodes use vanilla's `ROTATION_FACING`, so their front can point up or down as well. **Their front
texture has to read at any of six angles**, which the four-way blocks' fronts do not.

_Subtotal: 18 files._

### 2.3 The Storage Monitor — a thin panel

Template `block/tinted_monitor.json`, a box from `z=14` to `z=16` — two pixels deep, like an item frame.

| Slot     | Faces                 | UV                        | File                                  |
| -------- | --------------------- | ------------------------- | ------------------------------------- |
| `#front` | north (culled), south | full `0,0,16,16`          | `storage_monitor_front.png` |
| `#side`  | up, down              | `0,0,16,2` / `0,14,16,16` | `storage_monitor.png`       |
| `#side`  | west, east            | `14,0,16,16` / `0,0,2,16` | `storage_monitor.png`       |

The edge faces sample a **2-pixel strip** of the side texture, so only the outer two pixel columns and rows of
`storage_monitor.png` are ever visible. Everything drawn in its middle is wasted; a redraw should treat
that file as a frame edge rather than as a face.

**The count and the assigned item are drawn on top at runtime** by `client/render/StorageMonitorRenderer.java` —
they are not part of the texture, and the front face is the background they sit on. Keep its centre quiet.

_Subtotal: 2 files._

### 2.4 Grand total

| Group                              | Files   |
| ---------------------------------- | ------- |
| Plain cubes (7 blocks)             | 7       |
| Oriented cubes (9 blocks × 2)      | 18      |
| Storage Monitor                    | 2       |
| **Block textures**                 | **27**  |
| Item textures (below)              | 12      |
| **Everything**                     | **39**  |

---

## 3. Item textures

Flat 16×16 sprites, no variants, no tint.

| Item                       | File                                                                                                                                                                                                                                                        |
| -------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Storage Chip               | `item/storage_chip.png`                                                                                                                                                                                                                                     |
| Storage Manual             | `item/storage_manual.png`                                                                                                                                                                                                                                   |
| Tuner                      | `item/tuner.png`                                                                                                                                                                                                                                            |
| Config Card                | `item/config_card.png`                                                                                                                                                                                                                                      |
| Wireless Terminal          | `item/wireless_terminal.png`                                                                                                                                                                                                                                |
| Wireless Crafting Terminal | `item/wireless_crafting_terminal.png` — **placeholder**: currently a byte-for-byte copy of the plain terminal's sprite. The two sit in the same hotbar and have to be distinguishable at a glance; this is the one file in the mod that is knowingly wrong. |
| Backpack Terminal Upgrade  | `item/backpack_terminal_upgrade.png`                                                                                                                                                                                                                        |
| Sub-recipe Upgrade         | `item/sub_recipe_upgrade.png`                                                                                                                                                                                                                               |
| Substitution Upgrade       | `item/substitution_upgrade.png`                                                                                                                                                                                                                             |
| Speed Upgrade              | `item/speed_upgrade.png`                                                                                                                                                                                                                                    |
| Bulk Upgrade               | `item/bulk_upgrade.png`                                                                                                                                                                                                                                     |
| Workstation Upgrade        | `item/workstation_upgrade.png`                                                                                                                                                                                                                              |

Every **block** item uses its own oak-variant block model as its inventory icon
(`registerSimpleItemModel(..., variantModel(name, WoodVariant.DEFAULT))`), so there are no separate block-item
sprites and none are needed. A block whose icon should differ from its oak form would need its own item model,
which nothing currently wants.

---

## 4. Blocks that should be models rather than cubes

The user named one and the reasoning generalises. Each of these is a **proposal, not built** — they are listed in
the order the payoff justifies the work.

### 4.1 Backpack Dock — asked for by name

> _"backpack dock would look very good as a model instead of a block so items could be visible inside"_

A dock holds exactly one container item (§4.9) and its whole purpose is that you can see your pack is in it. As a
full cube, a wall of docks is indistinguishable from a wall of anything else, and whether a dock is loaded is only
answerable by clicking it.

**Half of this is now built.** The pack is rendered on the dock's front face by
`client/render/BackpackDockRenderer.java` — two thirds size, flattened, hanging just proud of the texture — which
is the part a player asked to see and which needed no new art. It also needed the dock's block entity to start
syncing what it holds; `setChanged` marks a chunk for saving and tells no client, which is the same mistake the
facade sync made in the same round.

**What is still proposed:** a shallow bracket — a back plate against the wall and two short arms — with the docked item
rendered as a **held item entity** between them, the way an item frame renders its contents. That needs:

- a new model `block/backpack_dock_frame_<variant>.json`, per variant, from a new template;
- a `BlockEntityRenderer` for `BackpackDockBlockEntity`, which does not exist yet (the dock has a block entity
  already, so this is a renderer and a registration rather than new world state);
- textures: the existing two per variant still work, with the front becoming the back plate. **No new files.**

The cost is the renderer. §10 applies: it must draw nothing when the dock is empty, and it must read the docked
stack from the block entity rather than asking the network.

### 4.2 Storage Monitor — already half a model, and the half that is missing shows

It has a thin template and a renderer, and the thing it draws is a number. What it does not draw is the _item_ at
a size worth looking at. A recessed frame with the item floating a pixel proud of it — again like an item frame —
would make a wall of monitors readable from across a room, which is the entire point of the block.

No new textures; the 2-pixel edge strip is already the right shape for a frame.

### 4.3 Artisan Bench and Salvage Bench — workbench silhouettes

Both are blocks you stand at, and both are currently cubes with a picture of a workbench on one side. A vanilla
crafting table gets away with that because everyone already knows it; a new block does not. A model with a raised
top surface and visible legs would read as furniture at a glance.

New template plus one model per variant each. Existing textures suffice — the front becomes the top's edge.

### 4.4 Storage Trim — the one that should stay a cube

Worth saying explicitly, because it is the block there is most of. A trim is wiring: it is placed by the hundred,
it takes facades, and its job is to be visually quiet. A model with depth would fight every facade it wears and
cost a mesh per trim in a base that may have thousands. **Leave it a cube.**

---

## 5. Notes for whoever redraws these

- **Draw undyed.** Every face is tinted at render time; a saturated texture cannot be dyed. Greys with a hint of
  the material's hue is the right register — look at how vanilla's own `white_wool` behaves under a banner tint.
- **Fronts identify the block.** A Storage Terminal, a Crafting Terminal, an Artisan Bench and a Salvage Bench sit
  next to one another in a wall and are told apart _only_ by their front texture. They should be distinguishable
  at a glance and at a distance, not by reading a small detail.
- **The three nodes' fronts are seen from six angles**, including from directly above and below.
- **The monitor's side texture is a 2-pixel strip.** Only its outer edge is visible.
- **Leave the monitor's front centre quiet.** A count and an item are drawn over it every frame.
