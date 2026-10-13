# Portion 9 — Auto salvage crash and focused search keys

Includes Portions 1–8. Direct user reports below preserve the user's exact wording; neither has a new Cellar
entry ID. The Auto fix continues **improve the auto part of salvadge** from Portion 8.

## Fixes and live checks

1. **instance crashed on auto salvage turn on**: the crash report shows Foxified Networking dereferencing the
   missing channel while Auto preview constructs NeoForge's FakePlayer. Both preview and automatic grinding
   now use a plain, unjoined Player actor with no server packet listener. Native grindstone hooks, protection,
   reserve checks, lossy salvage and XP banking remain in the same paths.
   - Link a grindstone, enable Grind first, add an iron-pickaxe allow entry and set 80% threshold.
   - Put a roughly half-worn enchanted iron pickaxe in connected storage. Open Auto while Off; its preview
     must leave the pickaxe and XP unchanged. Turn Auto on: the game should stay open, processed count should
     increase, and materials/XP should appear. Claim XP once, then again; the second claim should pay nothing.
   - Turn Auto off, save/reload the world and repeat. Curses, custom names, keep marks and reserved sources
     should remain protected. Full XP banks leave overflow orbs at the grindstone.
2. **pressing e when searching closes menu**: Salvage and automation-node search fields consumed characters
   after their physical key had already fallen through to the inventory-close shortcut. Focused typing now
   stays inside the field, including inventory/hotbar/drop bindings; Escape and picker navigation still work.
   - Click the Auto search field and type `emerald` or `leather`; E must appear without closing the bench.
   - Repeat in an Import/Export/Stock Node filter field. Check Backspace, Ctrl+A, paste and picker selection.
   - Escape dismisses an open picker first; with the picker closed it can close the menu. Outside the search
     field, the inventory key should still close the menu normally.

## Automated verification

The full build passes 336 unit tests with zero failures/errors/skips. All 27 required game tests pass both in
the isolated profile-dependency runner and without optional mods. A new networking regression checks Auto off/on preview, canceled native
take with intact source, plain fake actor identity, exact native-hook XP, overflow orbs and session cleanup.
It also runs alone with the profile's exact Foxified Networking 0.2.0+mc26.2 jar. Loader versions and final
deployment hashes are recorded in the staged portion manifest. No client or player world is launched by
these checks; visual typing and full-profile play remain the user's live checks above. Protocol stays 8.

Passing runs use the project's supported baseline NeoForge 26.2.0.63. An additional attempt with the profile's
26.2.0.90 failed before compiling this mod: NeoForm's generated Minecraft `HolderSet$1.contents()` has weaker
access than the patched public parent method. That upstream artifact-generation failure does not validate
or invalidate the salvage fix; the exact loader and complete profile still need the live check above.

## Deployment

Installation requires the target profile's game process to be stopped. The old jar is backed up, the staged
jar replaces `mods/vstorage-0.1.0.jar`, and SHA-256 is verified. No profile config or world data is edited.
