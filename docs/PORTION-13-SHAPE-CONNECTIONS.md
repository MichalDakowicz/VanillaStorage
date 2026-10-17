# Portion 13 — shape-aware copper surfaces and mixed block/slab joins

Portion 14 supersedes the inward-fold border expectation below. Use
`PORTION-14-STAIR-INNER-FOLDS.md` for the current stair tread/riser checks.

Includes Portions 1–12. This corrects the rejected stretched-face implementation and expands connections
across all decorative building forms. Decorative forms remain building material; no network wiring is added.

## Cellar task and live checks

**base coat slab and stair dont have the borders** (`8defb726`), reopened after the direct report
**base coat blocks are just streached standard block, make them fully functional and connecting, also tall
side of block to the slab to link would be amazing**.

1. Place a full Base Coat Block beside a bottom slab, with their front faces aligned. The lower half of the
   tall face should join the slab; the remaining exposed half should keep its border. Repeat with a top slab,
   on either side of the block, and rotate the arrangement. Hidden portions of the touching face disappear.
2. Make rows and corners of bottom slabs, top slabs and double slabs. Matching planes should form one
   surface; different heights should keep the step edge. Compare texture grain and frame thickness with
   a full block: one texture pixel stays one model pixel, with a two-pixel frame on actual outer edges.
3. Test straight/inner/outer stairs in all directions and both halves, alone and beside slabs/full blocks.
   Coplanar pieces of one stair should no longer show separate box frames. Treads, risers and genuine
   convex/concave edges retain borders. Waterlogged forms should retain native placement and fluid behavior.
4. Replace a neighbouring bottom slab with a top slab, change stair corner shape and remove a neighbour.
   Both sides should update without a stale join. Repeat across a chunk border, then reload chunks/resources.
5. Inspect inventory, held and dropped icons for slabs/stairs. Their isolated meshes use the same fixed-scale
   framing as world blocks. Existing worlds need no block replacement or data migration.

## Implementation and checks

Native shapes become eight-octant masks. Chunk meshing snapshots only 27 neighbour states and generates
occupied-to-empty surface planes. Coplanar masks join partial edges; overlapping native stair boxes are not
rendered independently. Field/frame samples reuse existing bitmap assets at one-to-one scale.

An isolated full cube retains six quads; an isolated half slab uses fourteen. Whole faces use existing
connected-tile shortcuts, rectangular partial faces use narrow frame strips, and irregular regions merge
affine texture samples. A bounded 512-entry cache is shared across building states and recreated on resource
reload. No per-tick work or graph scans are added. Item/fallback models share the same surface algorithm.

Six new pure regressions cover actual surface area, fixed UV scale, complete non-overlapping coverage for
2,048 varied regions, full-block/slab half joins, top/bottom symmetry, slab rows, merged stair back faces,
geometry budgets and outward winding. The new world regression covers every native stair/slab state,
including rotations/halves/waterlogging, and changes a neighbour without changing the target block.
The asset validator checks all five generated partial-form models against official native exposed volume,
checks culling and inherited item transforms, and rejects stretched UVs or duplicate patches.

Both datagen runs and all five native-model validations pass. The full build passes all 348 unit tests,
with zero failures, errors or skips. All 32 required world tests pass both with the installed profile's
optional integration mods and without optional mods. No game client is launched. Visual appearance, actual chunk/resource reload,
lighting and complete-profile behavior remain the live checks above. Baseline NeoForge 26.2.0.63 is used;
the earlier upstream NeoForm issue still prevents isolated exact-loader 26.2.0.90 testing. Protocol remains 9.

## Deployment

The tested jar is staged at `build/portions/portion-13/vstorage-0.1.0.jar`, from source commit
`fd821f26e52a01e0e133c7f2286427dfafe5bfce`. SHA-256:
`AFAA3D3A152425BC3B0F9C587D277889B84E31F20EF466142FB4FABD431885E3`.

Installed after the user closed Minecraft, on 17 October 2026 at 16:08:18 UTC (18:08:18 Warsaw), into
`C:\Users\MSI\AppData\Roaming\ModrinthApp\profiles\NeoForge 26.2\mods\vstorage-0.1.0.jar`.
The installed SHA-256 matches the staged jar. The previous Portion 12 jar is backed up at
`build/portions/portion-13/backup-20261017T160818Z/vstorage-0.1.0.jar`; its SHA-256 was verified before
replacement. No profile config or world data is changed. Live client checks remain pending.
