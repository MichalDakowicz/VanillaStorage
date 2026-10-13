# Portion 10 — terminal keys, Curios and optional overlays

Includes Portions 1–9. Four Cellar entries plus the direct Curios request are handled here. Original names
and spelling are retained so each live check can be found in Cellar. No profile config or world data is
edited during deployment.

## Keys: assign before testing

Controls → Vanilla Storage now lists **Open wireless terminal** and **Open backpack terminal (full screen)**.
Both start unbound; assign two free keys. They operate in-world with no screen open, so search typing cannot
trigger them. Regular right-click opening and the existing backpack side terminal remain available.

## Live checklist

1. **no keybind open for wireless terminal** (`e5c93cf0`), confirmed inventory-wide:
   link a Wireless Terminal, put it in an ordinary inventory slot and press its assigned key. The storage GUI
   should open without selecting/holding the item. Repeat with the crafting variant; its 3×3 should appear.
   Resize, use an inline workstation, then return; source slot remains protected against pickup, Shift-click,
   throw and hotbar swap. Outside normal wireless range, the existing refusal appears. With multiple linked
   items, selection order is main hand, offhand, other inventory slots, then Curios.
2. **and allow placing the terminal in curios** (direct request): a dedicated **Wireless terminal** Curios
   slot accepts both variants. Link first, equip it, remove inventory copies, then press the wireless key.
   Resize and repeat. Removing the equipped source must close/revoke access. Inactive/cosmetic slots supply
   nothing. Save/reload the world and verify the terminal remains equipped and opens its linked network.
3. **kebind to open the terminal from backpack upgrade** (`5b929661`), confirmed full GUI:
   install an enabled, linked terminal upgrade in a carried/equipped backpack and press the backpack-terminal
   key. The full crafting terminal should open directly. Check resizing and **B — Return to backpack**; return
   must select that backpack even when another unupgraded bag comes first in inventory. Source backpack cannot
   be Shift-deposited while it supplies access. Removing the upgrade or replacing the bag revokes the session.
4. **trash slot from a mod appears on the inventory gui itself** (`209abc6f`), including
   **and its icon gets separated from the container**: TrashSlot now anchors both pieces to the actual player
   inventory card. Check Terminal, Hub, Artisan Bench and Armory Rack at multiple GUI scales; drag/snap the
   native TrashSlot, reopen, resize and reload resources. Slot and icon should stay together outside the card.
   Node and Salvage use ordinary full panels and retain TrashSlot's native layouts.
5. **special jei button appear withing the tools ui** (`228ad369`), clarified in Cellar as
   **its actually ftb lib buttons after i reaxhecked**: expand Tool Link pages so they reach the configured FTB
   sidebar corner. FTB buttons should move to a free visible area; tooltips and clicks should follow the icons.
   Test normal terminal, native linked workstation composite and backpack terminal side window. FTB's edit
   mode remains available and its saved settings are unchanged. If an unusually large sidebar fills every free
   area, reduce it or resize the screen; the integration preserves native placement rather than discarding it.

## Verification and limits

Full build: 340 unit tests, zero failures/errors/skips. All 30 required world tests pass with the profile's
Sophisticated Backpacks/Core/Storage, Inventory Essentials, Balm/Kuma, Easy Anvils/PuzzlesLib and Curios jars;
all 30 also pass with optional mods absent. New tests open actual inventory and Curios source menus, check
range refusal, source locking/removal, full backpack opening, same-bag return, resize and upgrade removal.
Four pure geometry regressions cover stable free corners, expanded tool panes, detached-card gaps and a
screen without room. FTB 26.2.0.6 field/method signatures match its official source and shipped jar.

No client is launched. Native TrashSlot placement, FTB drawing/editing, key assignment and complete-profile
play remain live checks above. Passing tests use baseline NeoForge 26.2.0.63; the earlier .90 NeoForm artifact
generation error still prevents an exact-loader isolated run. Network protocol is now **9**.

Installation backs up the previous jar, checks that the profile game is stopped, and verifies SHA-256 after
copying `mods/vstorage-0.1.0.jar`. The staged manifest records source commit, hashes, backups and exact names.
