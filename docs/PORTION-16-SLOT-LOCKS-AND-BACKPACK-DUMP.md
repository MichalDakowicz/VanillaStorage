# Portion 16 — refill-safe slot locks and backpack dump

Inventory Move can keep Space held while opening a full terminal. The old keep mark added `vstorage:kept` to
fireworks, changing their component identity so Sophisticated Backpacks' refill filter treated them as another
resource. Refills could form a second stack instead of topping up the protected one.

Shift-right-click now reserves the player-inventory slot. The reservation lives on the player's Keep List and
never changes item components. It remains when the slot empties or refills, and when a different item is placed
there; moving an item leaves the reservation behind. Gold corners also mark empty reserved slots. Both full and
backpack terminals provide the lock control and tooltip. Old component locks migrate to their original slot
when observed and are stripped from the item. Legacy type pins convert to one slot when touched.

The backpack terminal now supports Space dump. Its Backpack/System inventory-target control selects the same
destination for Space and inventory shift-click. Both routes honor explicit locks, hotbar/offhand/armour toggles,
never-deposit rules and the locked owner backpack. Backpack insertion is transactional and independent of network
reach; full or partially full destinations leave refused items in player inventory. Existing pack-to-network
deposit controls retain their memory-slot behavior.

A key held while opening either terminal must be released before a fresh press can dump. Repeated key events
cannot dump again, including after typing in search and changing focus. This is a release/press rule, with no timer.

Keep-list save data has an optional `locked_slots` list, so old player data still loads. Toggle-button payloads
preserve current server slot locks to avoid stale client snapshots clearing a recent lock. Payload version is
now 10 because keep-list wire data changed; clients and server must use the updated build together.

## Validation

The world regressions check unchanged rocket identity, exact one-stack refill, dump protection, empty-slot
reservations, movement leaving the lock behind, old type pins, legacy component migration, save/wire round trips,
and stale toggle replies. The installed-backpack test invokes the real Sophisticated Refill Upgrade with exact
component matching: 16 protected fireworks plus 48 in the backpack become one 64-stack in the original slot.
It then exercises both dump destinations, the locked owner, full/partial capacity and closed-tab refusal.

Two Minecraft-free tests cover held-on-open, repeat suppression, release and fresh press. Full build passes
all 354 unit tests. Both complete world suites pass all 34 required tests: without optional mods, and with the
profile's Sophisticated, Easy Anvils, PuzzlesLib and Curios dependencies. The profile suite runs the real refill
and backpack dump checks; optional integration tests are no-ops in the baseline suite. Headless tests do not
validate physical keyboard behavior or rendering.

## Manual checks

1. In the full terminal, shift-right-click the top-right inventory slot holding fireworks. Confirm the gold corner
   appears and refilling from the backpack tops up that same stack. Empty and refill it; the slot remains protected.
2. Move those fireworks elsewhere. The old slot remains reserved, and the moved stack is eligible for dump.
   Shift-right-click the empty old slot to unlock it.
3. In the backpack terminal, lock/unlock a player slot with the same gesture. Select Backpack, then press Space:
   unprotected player items enter the backpack. Select System and repeat: they enter the network instead.
   Repeat with full and partially full backpack storage; refused items remain in inventory.
4. Hold Jump while opening each terminal with Inventory Move active. Holding/repeating Space must not dump.
   Release Space and press it again: one intentional dump goes to the selected destination. Typing spaces in
   search or an anvil name must still type normally.
