# Round 5 — two reports from the merged build

Branch: `fix/atlas-namespace-and-manual-npe`. Base: `main`, immediately after the phase-4/5 branch stack was
merged into it.

Two things were reported against the build that came out of that merge: **the textures do not load** and **the
Storage Manual crashes the game**. Both are fixed. The manual fix is **confirmed in a real game by the user**;
the texture fix is confirmed by the dev client's own log going from 667 bake failures to zero.

The texture report turned out to be **two independent faults** wearing the same symptom, and only one of them
was findable without running the game. That is the lesson of this round and it is written up honestly below.

---

## Fixed

### 1. Thirteen blocks failed to bake, and rendered as missing texture

**Symptom.** Most of the mod's blocks are purple-and-black in the creative tab.

**Cause.** `vs_cube_faced.json` and `vs_cube_faced_all.json` lift the overlay off the base coat with an element
drawn fractionally larger than the block, and their overlay faces carried no `uv`:

```json
{ "from": [-0.03, -0.03, -0.03], "to": [16.03, 16.03, 16.03],
  "faces": { "north": { "texture": "#overlay", "cullface": "north" } } }
```

**A face with no `uv` derives one from the element's own box.** That derivation is `[-0.03, -0.03, 16.03, 16.03]`,
which expands outward to whole texels and reaches `NativeImage.getTransparency`, which bounds-checks and throws:

```
Unable to bake model: 'Block{vstorage:export_node}[color=lime,facing=south]':
  java.lang.IllegalArgumentException: Cannot compute translucency out of bounds: [-1, -1, 17, 17] in 16x16 image
```

The model is dropped, so the block draws as missing texture. **667 warnings across 13 blocks** — the count is
per *blockstate*, so seven bad faces multiply by every colour and facing variant.

The two blocks that were *fine* are the proof: `vs_dock.json` and `vs_monitor.json` carry the same oversized
element and **do** declare `"uv": [0, 0, 16, 16]`, and `backpack_dock` and `storage_monitor` are exactly the two
blocks absent from the failure list. `storage_trim` uses `vs_cube`, which has no overlay element at all.

**Fix.** An explicit `"uv": [0, 0, 16, 16]` on all seven overlay faces. Not a smaller box — the 0.03 is what
stops the overlay z-fighting with the base coat underneath it.

**Verified.** `runClient` before: 667 `Unable to bake model`. After: 0, and no vstorage warning of any kind.

### 2. The joining base coat's four tiles were never on the atlas (§8.6)

A **second, independent** fault, found while investigating the first and latent behind it: even with every model
baking, `block/base/{interior,column,row,corner}` would still have been missing.

**Cause.** `assets/vstorage/atlases/blocks.json` is never read. `SpriteSourceList.load` derives the file from the
*atlas's* id with `FileToIdConverter.idToFile`, which is `id.withPath(...)` — and `withPath` keeps the namespace.
The block atlas is `AtlasIds.BLOCKS` = `minecraft:blocks`, so the only file it ever opens is
`assets/minecraft/atlases/blocks.json`.

Nothing logs. `SpriteSourceList.list` seeds the list with `MissingTextureAtlasSprite`, so `AtlasManager.get`
returns the missing-texture sprite rather than failing.

**Fix.** The definition file moved to `assets/minecraft/atlases/blocks.json`; contents unchanged, since the
`minecraft:directory` source scans `textures/block/base` across all namespaces and re-prefixes, so the PNGs stay
in `assets/vstorage/`. Confirmed against the 26.2 jars in `mods/`: both Sophisticated mods ship
`assets/minecraft/atlases/blocks.json`. JEI's `assets/jei/atlases/gui.json` is the rule restated, not an
exception — it registers an atlas of its own, id `jei:gui`.

**Not independently verified.** Fault 1 was hiding it. The jar is confirmed to contain the file at the right
path, but that the frame actually joins across a wall of trims still needs a look in-game (row R5-BUG-1).

### 3. The Storage Manual threw `NullPointerException` on every use

**Symptom.** Right-clicking the Storage Manual crashes the game.

**Cause.** `CHAPTERS` is a `List.of`, and **an immutable list does not answer `indexOf(null)` with `-1` the way
an `ArrayList` does — it throws**, because `List.of` forbids null elements and so refuses to be asked about one.
The constructor's javadoc promised an unknown chapter opens at the start; that held for a *misspelled* name and
failed for *no* name — which is what the no-argument constructor passes, and `VSClientInput` opens the manual
from the item with `new ManualScreen()`. The only path a player takes was the only path that threw.

**Fix.** `chapter == null ? 0 : Math.max(0, CHAPTERS.indexOf(chapter))`. Not by making `CHAPTERS` an `ArrayList`
(that gives up immutability for one method's null handling) and not by having the no-argument constructor pass
`CHAPTERS.getFirst()` (that fixes one caller and leaves `VSPanel.helpButton`'s `Supplier<String>` overload to
rediscover it).

**Verified in a real game by the user.**

---

## The new models

`models/tinted_backpack_dock.json` and `models/tinted_monitor.json` are now the block templates `vs_dock.json`
and `vs_monitor.json`. Three things had to change on the way in, and all three are the subject of
`API-NOTES-26.2.md` §44:

- **`"rotation": {"x": 0, "y": 0, "z": 90}`** is Blockbench's free-form rotation and cannot be written in a
  vanilla model at all (one axis, and only 0/±22.5/±45). The monitor's two 90° elements had the turn folded into
  their `from`/`to`, which is exact because a right-angle turn maps an axis-aligned box to an axis-aligned box.
  The result is a picture frame — bottom and top bars full width, left and right bars between them — which is
  what the rotation was drawing, and is how the fold was checked.
- **`"texture_size": [32, 32]`** on the dock rescales Blockbench's UVs; vanilla ignores the field and reads them
  as 16x16. Those UVs also ran **negative** (down to -2), which is fault 1 all over again. Since both models
  point at a flat placeholder, the authored UVs were dropped and MC derives them from the geometry — legal,
  undistorted, and in-bounds for every element.
- **`#missing`** became the mod's own contract: `#base` with `tintindex: 0` everywhere, so the blocks take the
  paint colour rather than sitting blank, and `#overlay` on the one outward face — the monitor's screen
  (element 0, north) and the dock's front panel (element 5, north).

**This is placeholder colouring, not art.** When the real textures are drawn, the faces are already pointed at
the right two slots; re-exporting from Blockbench with proper UVs is then the only change needed.

---

## Not fixed, and why

**No unit test was left behind for the manual crash.** The faulty expression is in the constructor of a `Screen`
subclass and `src/test/java` is deliberately Minecraft-free, so the class cannot be loaded there. The options
were to extract a three-token lookup into a game-free class purely to test it, or to leave it; I left it,
because the extracted class would exist only for the test.

**I called the texture cause wrong before running the game, and the way I got there is worth recording.** A full
static audit came back clean — all 23 registered blocks have a blockstate, all 59 blockstate/item files resolve
to models that exist, all 30 `vstorage:` texture references resolve to a PNG on disk, all 8 templates present —
and from that I concluded the atlas namespace was the only possible fault. It was *a* fault, and it was not *the*
fault. **Every file being present and every reference resolving says nothing about whether a model bakes**, and
the bake is where these blocks actually died. The audit could not have found it; one `runClient` and a grep did,
in a minute. §44 now says so in the notebook.

---

## Still needs a real game

| Row | Do this | Expect |
| --- | --- | --- |
| R5-BUG-1 | Place a 3x3 wall of Storage Trims, then a single isolated one | The wall's frame joins across the blocks (§8.6's interior/column/row/corner tiles); the isolated one keeps all four edges |
| R5-BUG-2 | Craft a Storage Manual, right-click it; then open the Hub and press "?" | Opens at *Quick start* from the item, at the Hub's chapter from the button. **Done — user confirmed no crash** |
| R5-BUG-3 | Look at a Backpack Dock and a Storage Monitor, placed and in the creative tab | The new geometry, tinted rather than blank. The monitor is a framed screen; the dock is its cradle |
| R5-BUG-4 | Paint a dock and a monitor with the Paint Brush | The body takes the colour (`tintindex: 0`); the overlay face does not |
