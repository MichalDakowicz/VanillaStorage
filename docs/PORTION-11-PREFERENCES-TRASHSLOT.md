# Portion 11 — persistent sorting, shared V and TrashSlot ownership

Includes Portions 1–10. Original Cellar task names retain the user's spelling. The sorting and default-key
reports arrived directly in chat; they are identified below without inventing Cellar entries.

## Changes and causes

Sort mode and direction were local fields initialized on every screen construction. Only resize carried
them across a reopen, so block, item and key opening all reset the selection. Both the full terminal and
backpack tab now read one client-config preference and save it immediately when their sort control changes.

Both opening mappings default to V. Shared presses send one request, preferring linked inventory/Curios
wireless sources and falling back to an accessible upgraded backpack. A separately assigned backpack-only
key still opens only a backpack terminal. Existing custom key assignments remain effective.

Tool Link embeds real native screens at local origin. Their init/render events previously replaced
TrashSlot's static screen context or drew the outer component inside a scaled child viewport. Marked child
screens now leave the outer TrashSlot owner alone, including on forwarded input. Native saved snaps also
refresh against current card bounds when idle. Free dragging, locks and visibility settings stay native.
The target profile has its backpack TrashSlot explicitly disabled; deployment backs up the save-state file
and changes only `sophisticatedbackpacks:backpack.enabled` to true to restore the requested slot.

The world run also exposed repeated Salvage Bench save errors before any item had been processed. Its
non-empty item codec rejected the initial air value. Empty history is now omitted, matching the existing
load default; actual processed-item history still persists. A regression collects codec errors explicitly
and checks untouched and active bench saves, including the restored last item and count.

## Live checklist

1. **trash slot from a mod appears on the inventory gui itself** (`209abc6f`), including
   **and its icon gets separated from the container**: open a backpack, open its terminal tab, switch linked
   workstation pages and return. TrashSlot should remain outside the real player inventory card, with no
   duplicate clipped slot near JEI bookmarks. Repeat in the full terminal with linked native workstations.
   Drag/snap, lock/unlock, resize, reopen and change GUI scale. Slot drawing and hitbox should stay together.
   Also open an ordinary top-level grindstone to confirm its native TrashSlot still appears normally.
2. **no keybind open for wireless terminal** (`e5c93cf0`) and
   **kebind to open the terminal from backpack upgrade** (`5b929661`), direct follow-up **make the keybind to
   be default to "v"**: check V in Controls. With only a linked wireless terminal in inventory/Curios, V opens
   its full GUI once. With only an upgraded backpack, V opens the full crafting terminal once. With both,
   the wireless source wins. Assign a different backpack key and verify that it opens the backpack directly.
   Existing custom bindings should not be overwritten. Reach checks and source-slot protection still apply.
3. Direct report **keybidn open changes sort mode to the deafault instead of taking the user chosen in menus**,
   clarified **actually it happens throu all opens**: choose Count, reverse it, close, then reopen by block,
   item, V, Curios and backpack upgrade. The chosen mode and direction should survive every route, resize,
   returning to the backpack side terminal, world reload and game restart. Change it from the backpack tab
   and repeat; the full terminal should inherit that latest selection. Choose Name/Mod and check likewise.
4. **improve the auto part of salvadge** (direct request): place an untouched Salvage Bench, save/reload,
   then process loot and save/reload again. Empty history should remain empty, actual processed count/last
   item should persist, and logs should contain no `last_processed` air serialization errors.

## Verification and limits

Full build passed: 340 unit tests, zero failures/errors/skips. All 30 required world tests passed with the
profile's compatibility jars and all 30 passed without optional mods. The targeted XP regression also passed
with the profile's exact Foxified Networking 0.2.0+mc26.2 jar. No empty-history serialization errors remain
in either final world-suite log. The backpack world regression now exercises shared-key fallback with no
wireless item, then checks protected source, resize, exact native return and backpack-only reopening.

The existing native XP-overflow assertion failed once in the first optional-mods-absent suite. Its isolated
run and the complete rerun passed; its cause was not reproduced. The assertion now includes actual orb XP,
orb count, take count, actor identity and session owner in failure output so a recurrence can be diagnosed.
This update does not claim to have fixed that intermittent assertion.

No client is launched. Rendering, gestures, key defaults and persistence across actual client restarts remain
the live checks above. Tests use baseline NeoForge 26.2.0.63 with the profile's exact optional-mod jars;
the earlier upstream NeoForm error still blocks an isolated exact-loader 26.2.0.90 run. Protocol remains 9.

## Deployment

Installed at `C:\Users\MSI\AppData\Roaming\ModrinthApp\profiles\NeoForge 26.2\mods\vstorage-0.1.0.jar`
on 2026-10-17 at 15:07:01 UTC, after checking the target process and visible Minecraft windows were absent.
Source commit: `2701a415b7516abbde228401e418f8705fe446f3`.
SHA-256: `2F9F66121898A602559F377FAC2EFC7F9C0C6BF68EE3B7428D64AC0142A6FC4E`.

The previous jar and exact TrashSlot save-state are backed up under
`build/portions/portion-11/backup-20261017T150701Z/`. The only profile setting changed was the existing
backpack visibility flag from false to true. The deployment manifest records both jar hashes and the repaired
config hash. World data was not edited. Validation logs are `build/portion-11-validation.log`,
`build/portion-11-vanilla-validation.log` and `build/portion-11-foxified-validation.log`.
