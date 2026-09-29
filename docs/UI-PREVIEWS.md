# Vanilla Storage UI previews

Generated pixel-art previews use the vanilla container palette, Minecraft's bitmap font and item textures,
and the layouts in the current screen/menu classes. Values and contents are sample data. Live screens still
draw through `VSPanel`; PNGs are review artifacts, not textures loaded by the mod.

Run `tools/generate_terminal_ui.py` for the [terminal preview](terminal-ui-preview.png), and
`tools/generate_ui_gallery.py` for the screens below. Both scripts work with Pillow. The local 26.2 merged
Minecraft jar supplies icons and font; without it, the scripts draw placeholder icons and fallback text.

## Contact sheets

- [Hub: seven tabs](vanilla-hub-gallery.png)
- [Other screens and overlays](vanilla-other-ui-gallery.png)

## Individual previews

| Screen | Preview |
| --- | --- |
| Network Hub: Map | [Map](ui-previews/hub-map.png) |
| Network Hub: Flow | [Flow](ui-previews/hub-flow.png) |
| Network Hub: Priority | [Priority](ui-previews/hub-priority.png) |
| Network Hub: Reserves | [Reserves](ui-previews/hub-reserves.png) |
| Network Hub: Cluster filter | [Cluster](ui-previews/hub-filter.png) |
| Network Hub: Groups | [Groups](ui-previews/hub-groups.png) |
| Network Hub: Health | [Health](ui-previews/hub-diagnostics.png) |
| Import Node | [Import](ui-previews/node-import.png) |
| Export Node | [Export](ui-previews/node-export.png) |
| Stock Node | [Stock](ui-previews/node-stock.png) |
| Artisan Bench | [Artisan Bench](ui-previews/artisan-bench.png) |
| Armory Rack | [Armory Rack](ui-previews/armory-rack.png) |
| Salvage Bench: Salvage | [Salvage](ui-previews/salvage.png) |
| Salvage Bench: Uncraft | [Uncraft](ui-previews/salvage-uncraft.png) |
| Salvage Bench: Automation | [Automation](ui-previews/salvage-automation.png) |
| Config Card | [Config Card](ui-previews/config-card.png) |
| Paint Brush face editor | [Faces](ui-previews/paint-faces.png) |
| Storage Manual | [Manual](ui-previews/storage-manual.png) |
| Workstations grid tab | [Workstations](ui-previews/workstations.png) |
| Vanilla workstation in crafting section | [Station page](ui-previews/station-composite.png) |
| Crafting planner overlay | [Planner](ui-previews/crafting-planner.png) |
| Network item picker | [Item picker](ui-previews/network-item-picker.png) |

Terminal preview shows Crafting and Tool Link shortcuts. Workstations list replaces item grid while player
inventory remains usable. Vanilla workstation pages run inside TerminalMenu, with native controls in the work
area and the network grid and player inventory still accessible. Modded stations retain their native screen with
the terminal item pane beside it. Gold helmet, diamond pickaxe, and torch sit flush beside terminal inventory
and toggle whether armour, hotbar, and offhand stay during quick deposit. A chosen tile — a kept slot, the open
station, craft mode on the left rail — is drawn pressed in (darker face, shadow on the top and left) rather than
with a blue edge. The left rail holds help, sort, craft mode and quick deposit; workstations are only the tabs on
the right, which fill a second column before an overflow tile appears.
