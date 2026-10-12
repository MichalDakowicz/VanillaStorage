# Portion 7 — Hub, routing and linked workstations

This cumulative build includes Portions 1–6. The user authorized automatic installation after checks pass
and stopped playing between portions. Deployment still checks that the profile's game is closed, backs up
the installed jar and verifies the new checksum.

## Cellar tasks and live checks

1. **text in clusters tab overlays itself** (`354e117f`): Hub priority values now occupy separate bounded
   lines, with complete values in hover text. Open the Priority ladder, set positive and negative priorities
   with several digits, and check that values do not overlap each other, buttons or cluster names.
2. **text appears like %s%s no clue what it presents** (`de7fc92f`): the user located this in clusters,
   priority and generally inside the Hub. Cluster names now use container item display names, which supply
   Sophisticated Storage's required translation arguments. Check barrel/chest cluster names throughout the
   Hub; literal `%s%s` should be gone.
3. **system doesnt work well with barrels (i think it just tries barrels and doent go further - in my case into chests)**
   (`7bbece4f`): deposits now continue through all eligible fallback destinations instead of stopping after
   three refusals. Both simulation and commit use one transaction. Put locked, filtered or full barrels
   ahead of an accepting chest; deposit an item the barrels reject. Check chest receives it and counts balance.
4. **salvage bench doenst use tool linoed grindstone** (`07ac2513`): following the user's choice, confirmed
   manual Salvage/Uncraft first uses an adopted grindstone on the same active network. The queue warns that
   enchantments will be removed. Native grindstone hooks, curses and XP payout apply; XP goes to that Tool
   Link's bank. Queue enchanted worn gear with a productive yield, check warning and preview, then confirm.
   Check materials and claim XP at the linked grindstone. Unlink grindstone and verify enchanted gear is
   refused. Renamed items and automated enchanted-item salvage remain refused. A full XP bank leaves overflow
   as real orbs beside the grindstone.
5. **anvil opens a separate gui** (`fa5443d2`): Easy Anvils replaces both vanilla block and menu identifiers.
   Its converted anvils now use their native `easyanvils:repair` menu inside the terminal. Open an anvil
   workstation tab, insert and rename an item, take the result, then switch back. Check terminal, search,
   inventory and cursor remain available, and native Easy Anvils behavior is preserved.
6. **tabs extend the availible space** (`6b861aea`): the user confirmed the Hub top tabs. Their total width
   now stays inside the content panel, including gaps, with a clickable area for every tab. Long labels clip
   within their own tab and show their full names on hover. Check every tab at your usual GUI scale and font;
   Priority, Cluster and the final Health tab must remain inside the Hub and selectable.

## Verification

Full build: 332 unit tests. Isolated game tests: all 23 required tests pass with the profile's Sophisticated
Backpacks/Core/Storage, Inventory Essentials, Balm/Kuma, Easy Anvils and PuzzlesLib jars. The vanilla runner
is checked separately to cover absent optional mods. New real-world regressions cover translated container
names; chest fallback after four refusing barrels; native grindstone preview/warning, material conservation,
XP banking, repeated attempts and full-bank overflow; native inline anvil insert/rename/take/close.

Three tab-width regressions cover normal labels, spare space, wide translated labels and extreme font
widths while checking strip bounds and selectable tab areas. Visual layout, native client widgets and
actual mouse gestures still need the live checks above.
