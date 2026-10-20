# Portion 8 — chainmail, functional Auto salvage and Cluster controls

This build includes Portions 1–7. The user requested automatic installation after checks pass. Installation
still requires the target Minecraft process to be stopped, backs up the old jar/config and verifies hashes.

## Requested changes and live checklist

1. **text in clusters tab overlays itself** (`354e117f`): the new screenshot exposed a second collision:
   the filter field at y30 was drawn over settings at y32. Cluster controls now have bounded columns on
   separate rows, a bordered search field below them and matching hit areas. Full labels appear on hover.
   The search field and picker button also receive native widget clicks before the panel consumes them.
   Check Cluster mode/components, sticky/guard, void/extract strategy, typing, picker and list entries.
   Entering the search field must not change a setting; every label should remain inside its own area.
2. **also add chainmale into uncraft** (direct user request; iron nuggets confirmed): all four chainmail
   pieces have data-driven base teardown recipes. At default efficiency 0.75 and floor rounding, undamaged
   helmet/chestplate/leggings/boots preview 33/54/47/27 iron nuggets. Damage scales returns; nearly broken
   pieces return one nugget. The explicit costs also let ordinary/automatic salvage process chainmail.
   Queue and confirm each piece; preview must leave armour untouched and consumption must return nuggets.
3. **improve the auto part of salvadge** (direct user request): Auto uses the bench's selected threshold,
   replacing the hidden server 10% cap. With an allow list for iron pickaxes, select 80%, put a roughly 50%
   durability pickaxe in connected storage and enable Auto. Check processed count and materials increase.
   At 40% the same pickaxe should remain protected. 100% allows any damaged gear, including 1 damage.
4. **improve the auto part of salvadge**: use the visible Allow list/Block list button. A block list excludes
   listed item types; an empty block list permits all eligible damaged gear. An empty allow list permits
   nothing. Search has its own row and opens the picker while typing. Click listed entries to remove them;
   Clear removes entries and pauses Auto. Check excluded tools, new items, names, trims, keep marks and
   network reserves remain safe. Filters are ghost entries and do not move inventory items.
5. **improve the auto part of salvadge**: link a grindstone, enable **Grind first**, then supply enchanted
   worn loot. Check material output and banked native XP. **Claim XP** works directly in Auto and cannot pay
   twice. With Grind off or no adopted grindstone, enchanted loot remains refused. Full banks leave XP orbs
   at the grindstone. Preview and skip-reason tooltips must not consume items or award XP.
6. **improve the auto part of salvadge**: check real status for off, missing allow-list entries, offline
   network, waiting redstone, no eligible preview items and readiness. Hover bottom status for next yields
   and skip reasons. Save/reload the world: filter mode, threshold, Grind, processed count and last item
   should survive. Redstone High/Low/Pulse should follow the chosen mode. Refresh updates linked station
   information without closing the screen.

## Server permission and deployment

New installs allow server-side Auto capability while every bench starts off with an empty allow list and
Grind off. Existing server config values remain authoritative. This profile's `salvageBench.automation`
was false; the user requested working automation, so deployment changes that one setting to true with
the original config backed up. Each bench's existing on/off selection still decides whether it runs.
No world inventory or bench settings are edited during deployment.

## Verification

Full build passes with 336 unit tests and all 26 required game tests. The installed dependency runner covers
Sophisticated Backpacks/Core/Storage, Inventory Essentials, Balm/Kuma, Easy Anvils and PuzzlesLib; the vanilla
runner checks absent optional mods. New game tests cover all chainmail recipes and tiny yields, per-bench
thresholds, opt-in native automatic grinding/XP, blacklist exclusion, reserves, protected gear, redstone,
actual progress, save/load, status/settings wire roundtrip, direct XP claim and safe Clear behavior.
An additional world test places 210 rejected named resources before valid gear and proves bounded attempts
still reach it across cache refreshes. No test launches the user's client; visual layout and gestures remain
the live checks above. Network protocol is version 8.
