# Portion 14 — unframed inward stair folds

Includes Portions 1–13. This corrects the border placement reported after Portion 13 without changing
native stair geometry or the fixed texture scale.

## Cellar task and live checks

**base coat slab and stair dont have the borders** (`8defb726`), reopened for the direct report
**stairs shouldnt have the border lines on the inner side between steps**.

1. Inspect a straight Base Coat Stair. Where the lower tread meets the foot of the riser, both faces should
   show plain copper up to the inward fold, with no frame strip on either side of that crease.
2. Make inner and outer stair corners, rotate them and repeat with upside-down stairs. Both legs of corner
   folds should remain unframed. The exposed step nosing and the stair's outside silhouette keep their borders.
3. Compare placed stairs with inventory/held/dropped items. Both use the same corrected surface algorithm.
   Check slab rows and the existing partial full-block/slab joins for regressions.

## Cause and correction

Portion 13 used the exposed-face mask for both geometry and border placement. A face hidden by the adjoining
step was absent from that mask, so the visible lower tread and riser each acquired a frame along their inward
fold. This was a framing rule error, not overlapping stair elements or stretched UVs.

The mesher now tracks visible faces separately from solid backing. Border placement follows the backing;
the resulting texture samples are clipped to actual visible coverage. A solid continuation removes the inner
border without emitting buried faces. Outer edges still face empty space and retain their frame. No new
bitmap assets, Minecraft API calls, per-tick work, network scans or protocol changes are introduced.

## Validation and deployment

The focused regression first reproduced the unwanted inner frame. It now checks both two-pixel strips at
inward folds and retained outer borders across straight/inner/outer shapes, four rotations and both halves.
A second regression checks exact visible coverage and one-to-one UV scale for 2,048 varied backing/visibility
pairs. Existing mixed-shape joins, surface areas and geometry budgets remain covered.

The full build passes all 350 unit tests with zero failures, errors or skips. All 32 required world tests
pass both with the profile's optional integration mods and without optional mods. Both datagen runs pass;
all five native surface-model checks pass, and the packaged stair meshes match the validated generated
models. Live client appearance remains for the user to confirm; no client is launched. Tests use baseline NeoForge 26.2.0.63;
the earlier upstream NeoForm issue still blocks isolated exact-loader 26.2.0.90 testing.

Installed on 17 October 2026 at 16:22:16 UTC (18:22:16 Warsaw) into
`C:\Users\MSI\AppData\Roaming\ModrinthApp\profiles\NeoForge 26.2\mods\vstorage-0.1.0.jar`.
The profile was stopped. The installed jar matches staged source commit
`36b258728f1607d44aeda3242a4eebd3b10d3e17` and SHA-256
`76E9E09E035184614CF60CD1C7E7637D3197D5D1C6BE0D3717635B536A64A03C`.
The previous Portion 13 jar was backed up and hash-verified at
`build/portions/portion-14/backup-20261017T162216Z/vstorage-0.1.0.jar`.
No profile config or world data was changed.
